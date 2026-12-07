/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.metrolist.shared.network.sharedOkHttpClient
import okio.Path.Companion.toOkioPath

/**
 * Channel logos and film posters. IPTV providers serve them from plain addresses, often a bare IP,
 * which the app's artwork loader (made for YouTube's image servers) rightly refuses.
 */
object TvImages {
    // Wikimedia (actors' photos) turns away clients that do not name themselves.
    private val client by lazy {
        sharedOkHttpClient
            .newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.host.endsWith("wikimedia.org")) {
                    chain.proceed(request.newBuilder().header("User-Agent", "Wakan/1.0 (IPTV catalog matching)").build())
                } else {
                    chain.proceed(request)
                }
            }.build()
    }

    @Volatile
    private var loader: ImageLoader? = null

    fun loader(context: Context): ImageLoader =
        loader ?: synchronized(this) {
            loader ?: ImageLoader
                .Builder(context.applicationContext)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
                .diskCache {
                    DiskCache
                        .Builder()
                        .directory(context.applicationContext.cacheDir.resolve("wakan-iptv-images").toOkioPath())
                        .maxSizeBytes(100L * 1024 * 1024)
                        .build()
                }.build()
                .also { loader = it }
        }
}

@Composable
fun TvImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    AsyncImage(
        model = url,
        contentDescription = null,
        imageLoader = TvImages.loader(LocalContext.current),
        contentScale = contentScale,
        modifier = modifier,
    )
}
