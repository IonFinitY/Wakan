/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.metrolist.android.MainActivity
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.wakan.link.WakanTvLink
import com.metrolist.shared.wakan.link.WakanTvLinkCodec
import com.metrolist.shared.wakan.link.WakanTvLinkEndpoint
import com.metrolist.shared.wakan.link.WakanTvLinkPeer
import com.metrolist.shared.wakan.link.WakanTvLinkServer
import com.metrolist.shared.wakan.link.WakanTvLinkTrustStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.provider.Settings as AndroidSettings

/**
 * On a TV, the link to the phones of the house: listening and found on the home network for as long as Wakan
 * runs, so a paired phone reaches it at any time. Only the setup screen opens it to a new phone, with its code.
 */
object WakanTvLinkHost {
    private var server: WakanTvLinkServer? = null

    private val mutableEndpoint = MutableStateFlow<WakanTvLinkEndpoint?>(null)

    /** Where the phones reach this TV; null until it listens. */
    val endpoint: StateFlow<WakanTvLinkEndpoint?> = mutableEndpoint.asStateFlow()

    /** At the app's start: on a TV only, off the main thread. */
    fun startOnTv(context: Context) {
        val app = context.applicationContext
        if (!app.isAndroidTv()) return
        // A party handed over by a phone needs the app on the screen, where its player is: brought there when it can be.
        WakanTvLink.onPartyArriving = {
            runCatching {
                app.startActivity(
                    Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                )
            }
        }
        Thread { val _ = start(app) }.start()
        WakanTvSyncHost.start(app)
    }

    /** The running server, started if needed; null when the TV is on no home network. Blocks: never on the main thread. */
    @Synchronized
    fun start(context: Context): WakanTvLinkServer? {
        server?.let { return it }
        val app = context.applicationContext
        val name = deviceName(app)
        val created = WakanTvLinkServer(me = { WakanTvLinkPeer(WakanTvLinkTrustStore.myId(), name) }, handle = WakanTvLink::handleOnTv)
        val started = runCatching { created.start() }.getOrNull() ?: return null
        server = created
        mutableEndpoint.value = started
        advertise(app.getSystemService(NsdManager::class.java), name, started.port)
        return created
    }
}

/** The device's own name, as Android settings show it; the model when it has none. */
internal fun deviceName(context: Context): String =
    (if (Build.VERSION.SDK_INT >= 25) AndroidSettings.Global.getString(context.contentResolver, AndroidSettings.Global.DEVICE_NAME) else null)
        ?.takeIf { it.isNotBlank() } ?: Build.MODEL

/** Lets the phones of the house find this TV, for as long as the app runs. */
private fun advertise(
    nsd: NsdManager,
    name: String,
    port: Int,
) {
    val listener =
        object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit

            override fun onRegistrationFailed(
                info: NsdServiceInfo,
                errorCode: Int,
            ) = Unit

            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit

            override fun onUnregistrationFailed(
                info: NsdServiceInfo,
                errorCode: Int,
            ) = Unit
        }
    val info =
        NsdServiceInfo().apply {
            serviceName = name
            serviceType = WakanTvLinkCodec.SERVICE_TYPE
            setPort(port)
        }
    val _ = runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
}
