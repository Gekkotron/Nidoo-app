package com.gekkotron.nidoo.alerts.media

import kotlinx.cinterop.ExperimentalForeignApi
import okio.Path
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.dateWithTimeIntervalSince1970

@OptIn(ExperimentalForeignApi::class)
internal actual fun setLastModified(path: Path, millis: Long): Boolean =
    NSFileManager.defaultManager.setAttributes(
        mapOf(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)),
        ofItemAtPath = path.toString(),
        error = null,
    )
