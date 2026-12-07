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

/** What the page reports back on each visit: where its player is. */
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
    private val onReport: (PcReport) -> Unit,
) {
    private var engine: EmbeddedServer<*, *>? = null
    private val media = ConcurrentHashMap<String, String>()
    private val nextKey = AtomicLong()
    private val json = Json { encodeDefaults = true }

    private var mdns: WakanMdns? = null

    /** The address by IP, for a computer that does not resolve the phone's name. */
    var directAddress: String? = null
        private set

    /** Starts listening; returns the address to open on the computer, or null without a home network. */
    fun start(): String? {
        val address = localAddress() ?: return null
        val server = listen(PREFERRED_PORT) ?: listen(0) ?: return null
        engine = server
        val port = runBlocking { server.engine.resolvedConnectors().first().port }
        directAddress = "http://${address.hostAddress}:$port/?t=$token"
        // Without the name the page still opens by IP, and finds another name for YouTube there.
        mdns = runCatching { WakanMdns(NAME, address).also { it.start() } }.getOrNull()
        return if (mdns != null) "http://$NAME.local:$port/?t=$token" else directAddress
    }

    fun stop() {
        mdns?.stop()
        mdns = null
        engine?.stop(200, 500)
        engine = null
        media.clear()
    }

    /** The page's address for [url], which the computer never sees. */
    fun mediaPath(url: String): String {
        val key = media.entries.firstOrNull { it.value == url }?.key ?: nextKey.incrementAndGet().toString(36).also { media[it] = url }
        // Old entries of a long session: forget the oldest ones.
        if (media.size > 2_000) media.keys.sortedBy { it.toLong(36) }.take(1_000).forEach(media::remove)
        return "/m/$key?t=$token"
    }

    private fun listen(port: Int): EmbeddedServer<*, *>? =
        runCatching {
            embeddedServer(
                CIO,
                serverConfig {
                    developmentMode = false
                    watchPaths = emptyList()
                    module {
                        routing {
                            get("/") {
                                if (call.request.queryParameters["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                call.respondText(page(), ContentType.Text.Html)
                            }
                            get("/state") {
                                val params = call.request.queryParameters
                                if (params["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                onReport(
                                    PcReport(
                                        positionMs = params["pos"]?.toDoubleOrNull()?.toLong() ?: 0,
                                        durationMs = params["dur"]?.toDoubleOrNull()?.toLong() ?: 0,
                                        playing = params["st"] == "1",
                                    ),
                                )
                                val state = now().copy(now = System.currentTimeMillis())
                                call.response.header(HttpHeaders.CacheControl, "no-store")
                                call.respondText(json.encodeToString(PcNow.serializer(), state), ContentType.Application.Json)
                            }
                            get("/m/{key}") {
                                if (call.request.queryParameters["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                val url = media[call.parameters["key"]] ?: return@get call.respond(HttpStatusCode.NotFound)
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
            val code = runCatching { connection.responseCode }.getOrElse { return null }
            if (code in 300..399) {
                val location = connection.getHeaderField(HttpHeaders.Location) ?: return null
                connection.disconnect()
                target = URI(target).resolve(location).toString()
            } else {
                return connection.takeIf { code in 200..299 }
            }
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

    private fun localAddress(): Inet4Address? =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(): String =
        PAGE
            .replace("%TOKEN%", token)
            .replace("%NAME%", NAME)
            .replace("%START%", escape(texts.start))
            .replace("%IDLE%", escape(texts.idle))
            .replace("%FULLSCREEN%", escape(texts.fullscreen))

    private companion object {
        const val PREFERRED_PORT = 8733
        const val NAME = "wakan"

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
</style>
<script src="https://cdn.jsdelivr.net/npm/hls.js@1"></script>
<script src="https://cdn.jsdelivr.net/npm/mpegts.js@1/dist/mpegts.min.js"></script>
<script src="https://www.youtube.com/iframe_api"></script>
</head><body>
<div id="idle"><h1 id="title">Wakan</h1><p id="sub">%IDLE%</p></div>
<div id="yt"></div><video id="v" playsinline></video>
<div id="start"><button id="go">%START%</button></div>
<button id="fs">%FULLSCREEN%</button>
<script>
const T="%TOKEN%";
// YouTube refuses its player in a page opened by IP address: go to the phone's name instead.
if(/^\d+\.\d+\.\d+\.\d+$/.test(location.hostname)){
  const port=location.port?":"+location.port:"",tail="/"+location.search;
  const names=["%NAME%.local",location.hostname.replace(/\./g,"-")+".sslip.io"];
  (async()=>{for(const n of names){try{const c=new AbortController();setTimeout(()=>c.abort(),2500);
    await fetch("http://"+n+port+"/state?t="+T,{mode:"no-cors",signal:c.signal});location.replace("http://"+n+port+tail);return}catch(e){}}})();
}
let ts=null,seq=-1,seekSeq=-1,kind="none",yt=null,ytReady=false,hls=null,want=null,offset=0;
const v=document.getElementById("v"),ytBox=document.getElementById("yt"),idle=document.getElementById("idle");
document.getElementById("go").onclick=()=>{document.getElementById("start").style.display="none";if(want)apply(want,true)};
document.getElementById("fs").onclick=()=>{if(document.fullscreenElement)document.exitFullscreen();else document.documentElement.requestFullscreen()};
document.ondblclick=()=>document.getElementById("fs").click();
function show(which){ytBox.style.display=which==="youtube"?"block":"none";v.style.display=which==="media"?"block":"none";idle.style.display=which==="none"?"flex":"none"}
function expected(s){return s.position+(s.playing?Math.max(0,Date.now()+offset-s.at):0)}
function stopAll(){if(hls){hls.destroy();hls=null}if(ts){ts.destroy();ts=null}v.pause();v.removeAttribute("src");v.load();if(ytReady)yt.stopVideo()}
function load(s){
  stopAll();kind=s.kind;
  document.getElementById("title").textContent=s.title||"Wakan";
  document.getElementById("sub").textContent=s.kind==="none"?"%IDLE%":s.subtitle;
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
function report(){
  if(kind==="youtube"&&ytReady)return"&pos="+Math.round(yt.getCurrentTime()*1000)+"&dur="+Math.round(yt.getDuration()*1000)+"&st="+(yt.getPlayerState()===1?1:0);
  if(kind==="media")return"&pos="+Math.round(v.currentTime*1000)+"&dur="+(isFinite(v.duration)?Math.round(v.duration*1000):0)+"&st="+(v.paused?0:1);
  return"";
}
function poll(){
  fetch("/state?t="+T+report(),{cache:"no-store"}).then(r=>r.json()).then(s=>{offset=s.now-Date.now();want=s;
    if(document.getElementById("start").style.display==="none")apply(s,false)}).catch(()=>{}).finally(()=>setTimeout(poll,700));
}
window.onYouTubeIframeAPIReady=()=>{if(want&&want.kind==="youtube"&&document.getElementById("start").style.display==="none")load(want)};
poll();
</script></body></html>
            """.trimIndent()
    }
}
