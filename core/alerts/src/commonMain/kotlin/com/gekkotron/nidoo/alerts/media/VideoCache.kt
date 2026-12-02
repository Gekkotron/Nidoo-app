package com.gekkotron.nidoo.alerts.media

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.ByteString.Companion.encodeUtf8
import kotlin.time.Clock

sealed interface VideoState {
    data class Downloading(val read: Long, val total: Long?) : VideoState {
        /** 0..1, or null when the size is not known (the gateway answers in one piece). */
        val fraction: Float? get() = total?.takeIf { it > 0 }?.let { (read.toFloat() / it).coerceIn(0f, 1f) }
    }

    data class Ready(val path: Path) : VideoState

    data class Failed(val failure: MediaFailure) : VideoState
}

/** Clips downloaded before playback: LRU by access time under [capBytes], [clipLimit] per clip (spec §6.3). */
class VideoCache(
    private val dir: Path,
    private val source: MediaSource,
    private val capBytes: Long = 200L * 1024 * 1024,
    private val clipLimit: Long = 25L * 1024 * 1024,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val fs = FileSystem.SYSTEM
    private val locksGuard = SynchronizedObject()
    private val locks = HashMap<String, Mutex>()

    private fun lockFor(name: String): Mutex = synchronized(locksGuard) { locks.getOrPut(name) { Mutex() } }

    /** Emits `Downloading` updates, then `Ready` (also at once on a hit) or `Failed`. */
    fun file(alertId: String, url: String): Flow<VideoState> = channelFlow {
        val target = fileFor(alertId, url)
        if (withContext(io) { touch(target) }) {
            send(VideoState.Ready(target))
            return@channelFlow
        }
        // One download per clip: a second collector waits, then finds the finished file.
        lockFor(target.name).withLock {
            if (withContext(io) { touch(target) }) {
                send(VideoState.Ready(target))
                return@channelFlow
            }
            send(VideoState.Downloading(0, null))
            val result = source.bytes(url, clipLimit) { read, total -> trySend(VideoState.Downloading(read, total)) }
            result.fold(
                onSuccess = { media ->
                    val stored = runCatching { withContext(io) { store(target, media.bytes) } }
                    stored.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                    send(
                        if (stored.isSuccess) VideoState.Ready(target)
                        else VideoState.Failed(MediaFailure.Unavailable(stored.exceptionOrNull()?.message ?: "could not store the clip")),
                    )
                },
                onFailure = { send(VideoState.Failed((it as? MediaException)?.failure ?: MediaFailure.Unavailable(it.message ?: "error"))) },
            )
        }
    }

    /** Deletes every clip ("Set up again"). */
    fun clear() {
        fs.listOrNull(dir)?.forEach { runCatching { fs.delete(it) } }
    }

    private fun fileFor(alertId: String, url: String): Path {
        val safe = alertId.replace(UNSAFE, "_").take(64)
        return dir / "$safe-${url.encodeUtf8().sha1().hex().take(8)}.mp4"
    }

    /** True for a complete clip; it also becomes the most recently used. */
    private fun touch(path: Path): Boolean = try {
        // okio returns null only for ENOENT; any other errno (ENOTDIR, EACCES) throws on Kotlin/Native.
        val meta = fs.metadataOrNull(path)
        meta != null && meta.isRegularFile && (meta.size ?: 0) > 0 && setLastModified(path, now())
    } catch (_: IOException) {
        false
    }

    private fun store(target: Path, bytes: ByteArray) {
        fs.createDirectories(dir)
        val part = dir / (target.name + ".part")
        try {
            fs.write(part) { write(bytes) }
            fs.atomicMove(part, target)
        } finally {
            runCatching { fs.delete(part) }
        }
        // Best effort: the clip is stored, a failed sweep must not turn that into a failure.
        try { evict(keep = target) } catch (_: IOException) {}
    }

    private fun evict(keep: Path) {
        val clips = fs.listOrNull(dir).orEmpty()
            .filter { it.name.endsWith(".mp4") }
            .mapNotNull { path -> fs.metadataOrNull(path)?.takeIf { it.isRegularFile }?.let { Triple(path, it.lastModifiedAtMillis ?: 0L, it.size ?: 0L) } }
            .sortedBy { it.second }
        var total = clips.sumOf { it.third }
        for ((clip, _, size) in clips) {
            if (total <= capBytes) break
            if (clip == keep) continue
            total -= size
            runCatching { fs.delete(clip) }
        }
    }

    private companion object {
        val UNSAFE = Regex("[^A-Za-z0-9._-]")
    }
}
