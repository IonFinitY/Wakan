/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.pc

import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the computer's page must show now; see the page's script for how it follows it. */
@Serializable
data class PcNow(
    /** Changes whenever the content does: the page loads anew. */
    val seq: Long = 0,
    /** "none", "youtube" (a YouTube ID) or "media" (a stream through this server). */
    val kind: String = "none",
    val id: String? = null,
    val src: String? = null,
    val hls: Boolean = false,
    val live: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    val playing: Boolean = false,
    /** Position at [at] (server clock, ms). */
    val position: Long = 0,
    val at: Long = 0,
    /** A seek asked from the phone, applied once per value of [seekSeq]. */
    val seekSeq: Long = 0,
    val seekTo: Long = -1,
    val now: Long = 0,
)

/** What the page reports back on each visit: where its player is, for what the phone shows now. */
data class PcReport(
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
)

/** The texts of the computer's page, in the user's language. */
data class PcPageTexts(
    val start: String,
    val idle: String,
    val fullscreen: String,
    val pair: String,
    val denied: String,
)

/** A computer asking to be let in, as the phone shows it. */
data class PcPairRequest(
    val id: String,
    /** The browser and system it says it runs, e.g. "Chrome · Windows"; empty when unknown. */
    val label: String,
    /** Its address on the network, which it cannot pretend. */
    val address: String,
)

/**
 * Lets a computer on the home network play what Wakan plays, in its browser, with nothing to install:
 * the phone serves the page and stays the remote. IPTV streams go through the phone, so the provider's
 * address and codes stay on it and the provider sees one connection.
 */
class WakanPcServer(
    private val token: String,
    private val texts: PcPageTexts,
    private val now: () -> PcNow,
    /** Each visit of a page: whether its user started it, and where its player is, when it plays what [now] gives. */
    private val onVisit: (started: Boolean, report: PcReport?) -> Unit,
) {
    private var engine: EmbeddedServer<*, *>? = null

    // The streams' addresses by key, the least recently asked first: a live playlist and its segments,
    // asked all the time, stay; finished segments go once there are too many.
    private val media =
        object : LinkedHashMap<String, String>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean =
                (size > MAX_MEDIA).also { if (it) keysByUrl.remove(eldest.value) }
        }
    private val keysByUrl = HashMap<String, String>()
    private val nextKey = AtomicLong()

    // The names and addresses the page may be opened by; any other Host is a foreign site's page.
    @Volatile private var hosts: Set<String> = emptySet()
    private val json = Json { encodeDefaults = true }

    private class Pairing(
        val request: PcPairRequest,
        val host: String,
        @Volatile var seenMs: Long,
        @Volatile var answer: Boolean? = null,
    )

    // A computer gets the key only once the phone allows it; the page keeps it, and asks again if it changes.
    private val pairings = ConcurrentHashMap<String, Pairing>()

    private var mdns: WakanMdns? = null

    /** The address by IP, for a computer that does not resolve the phone's name. */
    var directAddress: String? = null
        private set

    /**
     * Starts listening; returns the address to type on the computer, as short as it can be, or null when
     * the phone is on no local network (Wi-Fi, its own hotspot or Ethernet).
     */
    fun start(): String? {
        val address = localAddress() ?: return null
        val server = listen(PREFERRED_PORT) ?: listen(0) ?: return null
        engine = server
        val port = runBlocking { server.engine.resolvedConnectors().first().port }
        directAddress = "${address.hostAddress}:$port"
        hosts = knownHosts()
        // Without the name the page still opens by IP, and finds another name for YouTube there.
        mdns = runCatching { WakanMdns(NAME, address).also { it.start() } }.getOrNull()
        return if (mdns != null) "$NAME.local:$port" else directAddress
    }

    /** Computers waiting for the phone's answer, oldest first; one whose page closed drops out. */
    fun pendingPairs(): List<PcPairRequest> {
        val now = System.currentTimeMillis()
        pairings.values.removeIf { now - it.seenMs > 60_000 }
        return pairings.values
            .filter { it.answer == null && now - it.seenMs < 6_000 }
            .sortedBy { it.request.id }
            .map { it.request }
    }

    fun answerPair(
        id: String,
        allowed: Boolean,
    ) {
        pairings.values.firstOrNull { it.request.id == id }?.answer = allowed
    }

    /** Blocks for up to half a second: not on the main thread. */
    fun stop() {
        mdns?.stop()
        mdns = null
        engine?.stop(200, 500)
        engine = null
        synchronized(media) {
            media.clear()
            keysByUrl.clear()
        }
        pairings.clear()
    }

    /** The page's address for [url], which the computer never sees. */
    fun mediaPath(url: String): String {
        val key =
            synchronized(media) {
                keysByUrl[url]?.also { media[it] } ?: nextKey.incrementAndGet().toString(36).also {
                    media[it] = url
                    keysByUrl[url] = it
                }
            }
        return "/m/$key?t=$token"
    }

    private fun mediaUrl(key: String?): String? = key?.let { synchronized(media) { media[it] } }

    private fun knownHosts(): Set<String> {
        val addresses =
            runCatching {
                NetworkInterface.getNetworkInterfaces().toList()
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .filterNot { it.isLoopbackAddress }
                    .map { it.hostAddress }
            }.getOrDefault(emptyList())
        return setOf("$NAME.local") + addresses + addresses.map { it.replace('.', '-') + ".sslip.io" }
    }

    /** The name the browser used, as it says it in Host, without the port. */
    private fun hostAllowed(header: String?): Boolean {
        val name = header?.trim()?.lowercase()?.substringBefore(':')?.trimEnd('.') ?: return false
        if (name in hosts) return true
        // The phone may have changed network since it started.
        hosts = knownHosts()
        return name in hosts
    }

    private fun listen(port: Int): EmbeddedServer<*, *>? =
        runCatching {
            embeddedServer(
                CIO,
                serverConfig {
                    developmentMode = false
                    watchPaths = emptyList()
                    module {
                        intercept(ApplicationCallPipeline.Plugins) {
                            if (!hostAllowed(call.request.headers[HttpHeaders.Host])) {
                                call.respond(HttpStatusCode.Forbidden)
                                finish()
                            }
                        }
                        routing {
                            get("/") {
                                call.response.header(HttpHeaders.CacheControl, "no-store")
                                call.respondText(page(), ContentType.Text.Html)
                            }
                            get("/ping") { call.respondText("ok") }
                            get("/pair") {
                                val id = call.request.queryParameters["id"]?.takeIf { it.length in 8..40 } ?: return@get call.respond(HttpStatusCode.BadRequest)
                                val host = call.request.local.remoteAddress
                                val now = System.currentTimeMillis()
                                val pairing =
                                    pairings[id] ?: run {
                                        // A reloaded page asks anew: its earlier question goes away.
                                        pairings.entries.removeIf { it.value.host == host && it.value.answer == null }
                                        if (pairings.size > 20) return@get call.respond(HttpStatusCode.TooManyRequests)
                                        val label = describe(call.request.headers[HttpHeaders.UserAgent].orEmpty())
                                        Pairing(PcPairRequest("$now-$id", label, host), host, now).also { pairings[id] = it }
                                    }
                                pairing.seenMs = now
                                val answer =
                                    when (pairing.answer) {
                                        true -> "{\"state\":\"ok\",\"t\":\"$token\"}"
                                        false -> "{\"state\":\"no\"}"
                                        null -> "{\"state\":\"wait\"}"
                                    }
                                call.response.header(HttpHeaders.CacheControl, "no-store")
                                call.respondText(answer, ContentType.Application.Json)
                            }
                            get("/state") {
                                val params = call.request.queryParameters
                                if (params["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                val state = now().copy(now = System.currentTimeMillis())
                                // A page still on what played before, or still opening it, says nothing of what plays now.
                                val report =
                                    params["pos"]?.toDoubleOrNull()?.takeIf { params["seq"]?.toLongOrNull() == state.seq }?.let { position ->
                                        PcReport(
                                            positionMs = position.toLong(),
                                            durationMs = params["dur"]?.toDoubleOrNull()?.toLong() ?: 0,
                                            playing = params["st"] == "1",
                                        )
                                    }
                                onVisit(params["go"] == "1", report)
                                call.response.header(HttpHeaders.CacheControl, "no-store")
                                call.respondText(json.encodeToString(PcNow.serializer(), state), ContentType.Application.Json)
                            }
                            get("/m/{key}") {
                                if (call.request.queryParameters["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                val url = mediaUrl(call.parameters["key"]) ?: return@get call.respond(HttpStatusCode.NotFound)
                                relay(url, call.request.headers[HttpHeaders.Range])?.let { call.respond(it) }
                                    ?: call.respond(HttpStatusCode.BadGateway)
                            }
                        }
                    }
                },
            ) {
                connector {
                    host = "0.0.0.0"
                    this.port = port
                }
            }.also { it.start(wait = false) }
        }.getOrNull()

    /** Fetches [url] for the page: playlists rewritten to come back here, anything else passed through. */
    private suspend fun relay(
        url: String,
        range: String?,
    ): OutgoingContent? =
        withContext(Dispatchers.IO) {
            val connection = open(url, range) ?: return@withContext null
            val type = connection.contentType.orEmpty()
            val finalUrl = connection.url.toString()
            if ("mpegurl" in type.lowercase() || finalUrl.substringBefore('?').endsWith(".m3u8")) {
                val playlist = connection.inputStream.use { it.readBytes().decodeToString() }
                connection.disconnect()
                val text = rewrite(playlist, finalUrl)
                return@withContext object : OutgoingContent.ByteArrayContent() {
                    private val bytes = text.encodeToByteArray()
                    override val contentType = ContentType.parse("application/vnd.apple.mpegurl")

                    override fun bytes() = bytes
                }
            }
            val status = HttpStatusCode.fromValue(connection.responseCode)
            val length = connection.contentLengthLong.takeIf { it >= 0 }
            val contentRange = connection.getHeaderField(HttpHeaders.ContentRange)
            object : OutgoingContent.WriteChannelContent() {
                override val status = status
                override val contentType = runCatching { ContentType.parse(type) }.getOrNull() ?: ContentType.Application.OctetStream
                override val contentLength = length
                override val headers =
                    Headers.build {
                        append(HttpHeaders.AcceptRanges, "bytes")
                        contentRange?.let { append(HttpHeaders.ContentRange, it) }
                    }

                override suspend fun writeTo(channel: ByteWriteChannel) {
                    val buffer = ByteArray(64 * 1024)
                    try {
                        connection.inputStream.use { input ->
                            while (true) {
                                val read = withContext(Dispatchers.IO) { input.read(buffer) }
                                if (read < 0) break
                                channel.writeFully(buffer, 0, read)
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
            }
        }

    // Providers redirect, sometimes from https to http, which HttpURLConnection will not follow alone.
    private fun open(
        url: String,
        range: String?,
    ): HttpURLConnection? {
        var target = url
        repeat(6) {
            val connection = URL(target).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            range?.let { connection.setRequestProperty(HttpHeaders.Range, it) }
            val code =
                runCatching { connection.responseCode }.getOrElse {
                    connection.disconnect()
                    return null
                }
            if (code in 200..299) return connection
            val location = connection.getHeaderField(HttpHeaders.Location)
            connection.disconnect()
            if (code !in 300..399 || location == null) return null
            target = URI(target).resolve(location).toString()
        }
        return null
    }

    private fun rewrite(
        playlist: String,
        base: String,
    ): String {
        val uri = URI(base)
        val attribute = Regex("""URI="([^"]+)"""")
        return playlist.lines().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                line.startsWith("#") -> attribute.replace(line) { "URI=\"${mediaPath(uri.resolve(it.groupValues[1]).toString())}\"" }
                else -> mediaPath(uri.resolve(line.trim()).toString())
            }
        }
    }

    /**
     * The phone's address on the local network. Mobile data often carries a private 10.x address too, which
     * no computer can reach: only Wi-Fi, the phone's own hotspot and wired networks count.
     */
    private fun localAddress(): Inet4Address? =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }
            .filterNot { iface -> MOBILE.any { iface.name.startsWith(it) } }
            .sortedBy { iface -> LOCAL.indexOfFirst { iface.name.startsWith(it) }.let { if (it < 0) LOCAL.size else it } }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }

    /** "Chrome · Windows" and the like, for the phone's question. */
    private fun describe(agent: String): String {
        val browser =
            when {
                "Edg/" in agent -> "Edge"
                "OPR/" in agent -> "Opera"
                "Firefox/" in agent -> "Firefox"
                "Chrome/" in agent -> "Chrome"
                "Safari/" in agent -> "Safari"
                else -> null
            }
        val system =
            when {
                "Windows" in agent -> "Windows"
                "Mac OS" in agent -> "Mac"
                "Android" in agent -> "Android"
                "CrOS" in agent -> "ChromeOS"
                "Linux" in agent -> "Linux"
                else -> null
            }
        return listOfNotNull(browser, system).joinToString(" · ")
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    // For the script, as a JSON object; "<" escaped so that no text can close the script element.
    private fun scriptTexts(): String =
        json
            .encodeToString(
                MapSerializer(String.serializer(), String.serializer()),
                mapOf("idle" to texts.idle, "pair" to texts.pair, "denied" to texts.denied),
            ).replace("<", "\\u003c")

    private fun page(): String =
        PAGE
            .replace("%NAME%", NAME)
            .replace("%TEXTS%", scriptTexts())
            .replace("%START%", escape(texts.start))
            .replace("%IDLE%", escape(texts.idle))
            .replace("%FULLSCREEN%", escape(texts.fullscreen))
            .replace("%PAIR%", escape(texts.pair))

    private companion object {
        // Short and familiar, to be typed by hand: wakan.local:8080.
        const val PREFERRED_PORT = 8080
        const val NAME = "wakan"
        const val MAX_MEDIA = 2_000
        val MOBILE = listOf("rmnet", "ccmni", "pdp", "ppp", "tun", "wg", "clat", "v4-", "dummy", "ifb", "bt-pan", "p2p")
        val LOCAL = listOf("wlan", "swlan", "ap", "eth", "en", "wl")

        // The YouTube player is YouTube's own embed; HLS streams play through hls.js where the browser cannot.
        val PAGE =
            """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Wakan</title>
<style>
html,body{margin:0;height:100%;background:#000;color:#eee;font-family:sans-serif;overflow:hidden}
#yt,#v{position:absolute;inset:0;width:100%;height:100%;border:0;display:none;background:#000}
#idle{position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;text-align:center;padding:24px}
#idle h1{margin:0;font-size:5vmin}#idle p{margin:0;opacity:.7;font-size:2.6vmin}
#start{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;background:rgba(0,0,0,.85);z-index:9}
#start button{font-size:3vmin;padding:2vmin 5vmin;border:0;border-radius:6vmin;background:#f2c14e;color:#111;cursor:pointer}
#fs{position:absolute;right:16px;bottom:16px;z-index:8;opacity:.25;font-size:14px;padding:8px 14px;border:0;border-radius:16px;background:#333;color:#eee;cursor:pointer}
#fs:hover{opacity:1}
#pair{position:absolute;inset:0;display:none;align-items:center;justify-content:center;flex-direction:column;gap:2vmin;background:#000;z-index:10;text-align:center;padding:24px}
#pair h1{margin:0;font-size:5vmin;color:#f2c14e}#pair p{margin:0;font-size:3vmin;opacity:.85}
</style>
<script src="https://cdn.jsdelivr.net/npm/hls.js@1.7.5/dist/hls.min.js" integrity="sha384-OYXwUsBNRex9vwWB4Qxhv5BJQXmysScivKT6Q/AC3xiCOcczxtUcVMrTZ4DbM7M2" crossorigin="anonymous"></script>
<script src="https://cdn.jsdelivr.net/npm/mpegts.js@1.8.2/dist/mpegts.js" integrity="sha384-sQp+4cJv0jChNCYvgy6W0RSfQZB/w6d3ZTDoIBlY4Uorfw4PLS56T2yM2z47bSkl" crossorigin="anonymous"></script>
<script src="https://www.youtube.com/iframe_api"></script>
</head><body>
<div id="idle"><h1 id="title">Wakan</h1><p id="sub">%IDLE%</p></div>
<div id="yt"></div><video id="v" playsinline></video>
<div id="start"><button id="go">%START%</button></div>
<button id="fs">%FULLSCREEN%</button>
<div id="pair"><h1>Wakan</h1><p id="pairText">%PAIR%</p></div>
<script>
const TX=%TEXTS%;
let T=localStorage.getItem("wakanT")||"";
// YouTube refuses its player in a page opened by IP address: go to the phone's name instead.
const byIp=/^\d+\.\d+\.\d+\.\d+$/.test(location.hostname);
if(byIp){
  const port=location.port?":"+location.port:"";
  const names=["%NAME%.local",location.hostname.replace(/\./g,"-")+".sslip.io"];
  (async()=>{for(const n of names){try{const c=new AbortController();setTimeout(()=>c.abort(),2500);
    await fetch("http://"+n+port+"/ping",{mode:"no-cors",signal:c.signal});location.replace("http://"+n+port+"/");return}catch(e){}}
    begin()})();
}
let ts=null,seq=-1,seekSeq=-1,kind="none",yt=null,ytReady=false,hls=null,want=null,offset=0,started=false;
const v=document.getElementById("v"),ytBox=document.getElementById("yt"),idle=document.getElementById("idle");
document.getElementById("go").onclick=()=>{document.getElementById("start").style.display="none";started=true;if(want)apply(want,true)};
document.getElementById("fs").onclick=()=>{if(document.fullscreenElement)document.exitFullscreen();else document.documentElement.requestFullscreen()};
document.ondblclick=()=>document.getElementById("fs").click();
function show(which){ytBox.style.display=which==="youtube"?"block":"none";v.style.display=which==="media"?"block":"none";idle.style.display=which==="none"?"flex":"none"}
function expected(s){return s.position+(s.playing?Math.max(0,Date.now()+offset-s.at):0)}
function stopAll(){if(hls){hls.destroy();hls=null}if(ts){ts.destroy();ts=null}v.pause();v.removeAttribute("src");v.load();if(ytReady)yt.stopVideo()}
function load(s){
  stopAll();kind=s.kind;
  document.getElementById("title").textContent=s.title||"Wakan";
  document.getElementById("sub").textContent=s.kind==="none"?TX.idle:s.subtitle;
  document.title=s.title?s.title+" – Wakan":"Wakan";
  show(s.kind);
  if(s.kind==="youtube"){
    const start=expected(s)/1000;
    if(yt&&ytReady){yt.loadVideoById({videoId:s.id,startSeconds:start})}
    else if(!yt&&window.YT&&YT.Player){yt=new YT.Player("yt",{videoId:s.id,playerVars:{autoplay:1,start:Math.floor(start),rel:0,playsinline:1},
      events:{onReady:()=>{ytReady=true;if(want)sync(want)}}})}
  }else if(s.kind==="media"){
    if(s.hls&&!v.canPlayType("application/vnd.apple.mpegurl")&&window.Hls&&Hls.isSupported()){hls=new Hls();hls.loadSource(s.src);hls.attachMedia(v)}
    // A live MPEG-TS stream, which browsers do not play themselves; anything else, the browser's own way.
    else if(s.live&&window.mpegts&&mpegts.isSupported()){
      ts=mpegts.createPlayer({type:"mpegts",isLive:true,url:new URL(s.src,location.href).href});
      ts.on(mpegts.Events.ERROR,()=>{if(ts){ts.destroy();ts=null;v.src=s.src;if(want&&want.playing)v.play().catch(()=>{})}});
      ts.attachMediaElement(v);ts.load();
    }
    else v.src=s.src;
    if(!s.live&&s.position>0)v.addEventListener("loadedmetadata",()=>{v.currentTime=expected(s)/1000},{once:true});
  }
}
function sync(s){
  if(kind==="youtube"&&ytReady){
    const st=yt.getPlayerState();
    if(s.playing&&st!==1&&st!==3)yt.playVideo();
    if(!s.playing&&st===1)yt.pauseVideo();
    if(Math.abs(yt.getCurrentTime()*1000-expected(s))>2500)yt.seekTo(expected(s)/1000,true);
  }else if(kind==="media"){
    if(!s.live&&s.seekSeq!==seekSeq){seekSeq=s.seekSeq;if(s.seekTo>=0)v.currentTime=s.seekTo/1000}
    if(s.playing&&v.paused)v.play().catch(()=>{});
    if(!s.playing&&!v.paused)v.pause();
  }
}
function apply(s,force){if(s.seq!==seq||force){seq=s.seq;seekSeq=s.seekSeq;load(s)}sync(s)}
// Where the player is, for the content of seq; nothing until it has opened it. The phone takes over
// playback only from a page whose user started it.
function report(){
  const go="&go="+(started?1:0);
  if(kind==="youtube"&&ytReady&&yt.getDuration()>0)return go+"&seq="+seq+"&pos="+Math.round(yt.getCurrentTime()*1000)+"&dur="+Math.round(yt.getDuration()*1000)+"&st="+(yt.getPlayerState()===1?1:0);
  if(kind==="media"&&v.readyState>0)return go+"&seq="+seq+"&pos="+Math.round(v.currentTime*1000)+"&dur="+(isFinite(v.duration)?Math.round(v.duration*1000):0)+"&st="+(v.paused?0:1);
  return go;
}
// The phone lets this computer in once; the key it gives stays in the browser.
function pair(){
  const box=document.getElementById("pair"),id=Math.random().toString(36).slice(2)+Math.random().toString(36).slice(2);
  box.style.display="flex";document.getElementById("pairText").textContent=TX.pair;
  const ask=()=>fetch("/pair?id="+id,{cache:"no-store"}).then(r=>r.json()).then(a=>{
    if(a.state==="ok"){T=a.t;localStorage.setItem("wakanT",T);box.style.display="none";poll()}
    else if(a.state==="no")document.getElementById("pairText").textContent=TX.denied;
    else setTimeout(ask,1000)}).catch(()=>setTimeout(ask,2000));
  ask();
}
function poll(){
  fetch("/state?t="+T+report(),{cache:"no-store"}).then(r=>{
    if(r.status===404){localStorage.removeItem("wakanT");T="";pair();throw 0}
    return r.json()}).then(s=>{offset=s.now-Date.now();want=s;
    if(document.getElementById("start").style.display==="none")apply(s,false);setTimeout(poll,700)}).catch(e=>{if(e!==0)setTimeout(poll,700)});
}
function begin(){if(T)poll();else pair()}
window.onYouTubeIframeAPIReady=()=>{if(want&&want.kind==="youtube"&&document.getElementById("start").style.display==="none")load(want)};
if(!byIp)begin();
</script></body></html>
            """.trimIndent()
    }
}
