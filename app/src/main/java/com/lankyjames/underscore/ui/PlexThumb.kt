package com.lankyjames.underscore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest

/**
 * A Plex thumbnail through the photo transcoder. The token goes in a header and the cache key
 * leaves it out, so it never lands in a URL or on disk (same as the grid).
 */
@Composable
fun PlexThumb(path: String?, thumbs: Thumbnails, width: Int, height: Int, modifier: Modifier = Modifier) {
    Box(modifier.background(AmbienceTokens.Placeholder)) {
        if (path == null) return@Box
        val context = LocalPlatformContext.current
        val request = remember(path, thumbs, width, height) {
            ImageRequest.Builder(context)
                .data(thumbs.url(path, width, height))
                .httpHeaders(NetworkHeaders.Builder().set("X-Plex-Token", thumbs.token).build())
                .memoryCacheKey(thumbs.cacheKey(path, width, height))
                .diskCacheKey(thumbs.cacheKey(path, width, height))
                .build()
        }
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
