package com.gekkotron.nidoo.alerts.media

import okio.Path

internal actual fun setLastModified(path: Path, millis: Long): Boolean = path.toFile().setLastModified(millis)
