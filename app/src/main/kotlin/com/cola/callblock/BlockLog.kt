package com.cola.callblock

import android.content.Context
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

data class BlockEntry(
    val timestampMs: Long,
    val subId: Int,
    val number: String,
    val reason: String,   // "master" | "all" | "unknown"
)

object BlockLog {
    private const val FILE = "blocked.log"
    private const val MAX_LINES = 500

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    @Synchronized
    fun append(ctx: Context, entry: BlockEntry) {
        val f = file(ctx)
        val line = "${entry.timestampMs}\t${entry.subId}\t${entry.number}\t${entry.reason}\n"
        f.appendText(line)
        // Trim if file gets too long.
        val lines = f.readLines()
        if (lines.size > MAX_LINES) {
            f.writeText(lines.takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
        }
        notifyChanged()
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
        notifyChanged()
    }

    fun read(ctx: Context): List<BlockEntry> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { parse(it) }.asReversed()
    }

    private fun parse(line: String): BlockEntry? {
        val parts = line.split("\t")
        if (parts.size < 4) return null
        return BlockEntry(
            timestampMs = parts[0].toLongOrNull() ?: return null,
            subId = parts[1].toIntOrNull() ?: -1,
            number = parts[2],
            reason = parts[3],
        )
    }

    // --- change notifications ------------------------------------------------

    private val listeners = mutableSetOf<() -> Unit>()

    @Synchronized
    private fun notifyChanged() {
        listeners.toList().forEach { it() }
    }

    fun changes(ctx: Context): Flow<List<BlockEntry>> = callbackFlow {
        val cb = { trySend(read(ctx)).isSuccess; Unit }
        synchronized(BlockLog) { listeners.add(cb) }
        trySend(read(ctx))
        awaitClose { synchronized(BlockLog) { listeners.remove(cb) } }
    }
}
