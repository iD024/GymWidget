package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import kotlinx.serialization.encodeToString
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Atomic local JSON file implementation of [WorkoutStore].
 * Writes synchronously to a sibling temp file, flushes to storage, and atomically replaces the target file.
 */
class JsonFileWorkoutStore(file: Path) : WorkoutStore {

    constructor(file: File) : this(file.toPath())

    private val targetFile: Path = file.toAbsolutePath().normalize()
    private val lock = Any()

    override fun load(): AppState? = synchronized(lock) {
        if (!Files.exists(targetFile)) {
            return null
        }
        val raw = Files.readString(targetFile, StandardCharsets.UTF_8)
        decodeValidatedJson(raw, "AppState", ::validateAppState)
    }

    override fun save(state: AppState) {
        validateAppState(state)
        val payload = storageJson.encodeToString(state).toByteArray(StandardCharsets.UTF_8)
        synchronized(lock) {
            val parentDir = checkNotNull(targetFile.parent) {
                "Store path must have a parent directory: $targetFile"
            }
            Files.createDirectories(parentDir)
            val tempFile = Files.createTempFile(parentDir, ".${targetFile.fileName}.", ".tmp")
            try {
                writeAndFlush(tempFile, payload)
                moveAtomically(tempFile, targetFile)
            } finally {
                Files.deleteIfExists(tempFile)
            }
        }
    }

    private fun writeAndFlush(tempFile: Path, payload: ByteArray) {
        FileChannel.open(
            tempFile,
            StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING,
        ).use { channel ->
            val buffer = ByteBuffer.wrap(payload)
            while (buffer.hasRemaining()) {
                channel.write(buffer)
            }
            channel.force(true)
        }
    }

    private fun moveAtomically(source: Path, target: Path) {
        try {
            Files.move(
                source,
                target,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source,
                target,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
