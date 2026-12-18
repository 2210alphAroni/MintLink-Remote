package com.roni.mintlink.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Thrown when the laptop connection ends while a reply is awaited. */
class ConnectionClosedException(message: String) : Exception(message)

/**
 * Buffered mailbox for request replies (hello/pair/auth).
 *
 * Every JSON message from the laptop is offered here as it arrives,
 * whether or not anyone is waiting yet, so a fast reply can never be
 * lost the way it could with a no-replay SharedFlow. Messages that do
 * not match the awaited types are kept for the next await instead of
 * being dropped. Closing the mailbox fails every current and future
 * await immediately with the reason, instead of a long silent timeout.
 */
class ReplyMailbox {
    private val channel = Channel<JSONObject>(Channel.UNLIMITED)
    private val pending = ArrayDeque<JSONObject>()

    @Volatile
    private var closedReason: String? = null

    fun offer(message: JSONObject) {
        channel.trySend(message)
    }

    fun close(reason: String) {
        if (closedReason == null) closedReason = reason
        channel.close(ConnectionClosedException(reason))
    }

    /**
     * Waits up to [timeoutMs] for a message whose "t" is in [types].
     * Returns null on timeout; throws [ConnectionClosedException] if
     * the connection ends first.
     */
    suspend fun await(types: Set<String>, timeoutMs: Long): JSONObject? {
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val message = iterator.next()
            if (message.optString("t") in types) {
                iterator.remove()
                return message
            }
        }
        closedReason?.let { throw ConnectionClosedException(it) }
        return withTimeoutOrNull(timeoutMs) {
            while (true) {
                val message = try {
                    channel.receive()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ClosedReceiveChannelException) {
                    throw ConnectionClosedException(
                        closedReason ?: "Connection to the laptop ended",
                    )
                }
                if (message.optString("t") in types) return@withTimeoutOrNull message
                pending.addLast(message)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
    }
}
