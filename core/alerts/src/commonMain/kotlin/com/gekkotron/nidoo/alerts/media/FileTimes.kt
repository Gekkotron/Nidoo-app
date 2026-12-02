package com.gekkotron.nidoo.alerts.media

import okio.Path

/** Sets a file's modification time (the clip cache's access time). False when it could not be set. */
internal expect fun setLastModified(path: Path, millis: Long): Boolean
