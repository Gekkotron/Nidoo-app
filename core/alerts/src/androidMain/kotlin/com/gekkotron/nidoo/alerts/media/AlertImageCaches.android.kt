package com.gekkotron.nidoo.alerts.media

import android.content.Context
import coil3.disk.DiskCache
import okio.Path.Companion.toOkioPath

private const val MAX_BYTES = 64L * 1024 * 1024

fun alertImageCache(context: Context): AlertImageCache = AlertImageCache(
    DiskCache.Builder().directory(context.cacheDir.resolve("alerts/image").toOkioPath()).maxSizeBytes(MAX_BYTES).build(),
)
