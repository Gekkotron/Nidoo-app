package com.gekkotron.nidoo.alerts.media

import android.content.Context
import okio.Path.Companion.toOkioPath

/** The clips live in `cacheDir/alerts/video`, where earlier versions put them. */
fun videoCache(context: Context, source: MediaSource): VideoCache = VideoCache(context.cacheDir.resolve("alerts/video").toOkioPath(), source)
