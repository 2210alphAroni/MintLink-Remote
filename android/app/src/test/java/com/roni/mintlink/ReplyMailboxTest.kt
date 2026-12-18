package com.roni.mintlink

import com.roni.mintlink.net.ConnectionClosedException
import com.roni.mintlink.net.ReplyMailbox
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ReplyMailboxTest {

    @Test
    fun `reply that arrives before await is not lost`() = runBlocking {
        val mailbox = ReplyMailbox()
        mailbox.offer(JSONObject().put("t", "pair_ok").put("token", "abc"))
        val reply = mailbox.await(setOf("pair_ok", "error"), 1000)
        assertEquals("abc", reply?.optString("token"))
    }

    @Test
    fun `non matching messages are kept for the next await`() = runBlocking {
        val mailbox = ReplyMailbox()
        mailbox.offer(JSONObject().put("t", "status"))
        mailbox.offer(JSONObject().put("t", "pair_ok").put("token", "xyz"))
        assertEquals("xyz", mailbox.await(setOf("pair_ok"), 1000)?.optString("token"))
        assertEquals("status", mailbox.await(setOf("status"), 1000)?.optString("t"))
    }

    @Test
    fun `timeout returns null`() = runBlocking {
        assertNull(ReplyMailbox().await(setOf("pair_ok"), 50))
    }

    @Test
    fun `close fails a waiting await immediately`() = runBlocking {
        val mailbox = ReplyMailbox()
        val waiting = async {
            try {
                mailbox.await(setOf("pair_ok"), 10000)
                fail("Expected ConnectionClosedException")
            } catch (expected: ConnectionClosedException) {
                expected.message
            }
        }
        delay(50)
        mailbox.close("Connection to the laptop ended")
        assertEquals("Connection to the laptop ended", waiting.await())
    }
}
