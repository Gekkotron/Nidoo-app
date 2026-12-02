package com.gekkotron.nidoo.alerts.media

import android.content.Context
import okio.Path.Companion.toOkioPath

fun alertImageCache(context: Context): AlertImageCache = alertImageCache(context.cacheDir.resolve("alerts/image").toOkioPath())
