package com.roni.mintlink

import com.roni.mintlink.voice.VoiceCommands
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandsTest {

    @Test
    fun `bangla guide commands map to actions`() {
        assertEquals(
            VoiceCommands.Result.RunAction("terminal"),
            VoiceCommands.parse("টার্মিনাল খোলো"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("browser"),
            VoiceCommands.parse("ব্রাউজার খোলো"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("files"),
            VoiceCommands.parse("ফাইল খোলো"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("screenshot"),
            VoiceCommands.parse("স্ক্রিনশট নাও"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("volume_up"),
            VoiceCommands.parse("ভলিউম বাড়াও"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("volume_down"),
            VoiceCommands.parse("ভলিউম কমাও"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("mute"),
            VoiceCommands.parse("শব্দ বন্ধ করো"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("brightness_up"),
            VoiceCommands.parse("আলো বাড়াও"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("brightness_down"),
            VoiceCommands.parse("আলো কমাও"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("media_next"),
            VoiceCommands.parse("পরের গান"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("lock"),
            VoiceCommands.parse("লক করো"),
        )
    }

    @Test
    fun `dangerous commands need confirmation`() {
        assertEquals(
            VoiceCommands.Result.NeedsConfirmation("shutdown"),
            VoiceCommands.parse("ল্যাপটপ বন্ধ করে দাও"),
        )
        assertEquals(
            VoiceCommands.Result.NeedsConfirmation("restart"),
            VoiceCommands.parse("রিস্টার্ট করো"),
        )
        assertEquals(
            VoiceCommands.Result.NeedsConfirmation("sleep"),
            VoiceCommands.parse("ঘুম পাড়াও"),
        )
    }

    @Test
    fun `dictation types the rest of the sentence`() {
        assertEquals(
            VoiceCommands.Result.TypeText("আসসালামু আলাইকুম"),
            VoiceCommands.parse("লেখো আসসালামু আলাইকুম"),
        )
    }

    @Test
    fun `money and secret work is refused`() {
        assertEquals(VoiceCommands.Result.Refused, VoiceCommands.parse("বিকাশে টাকা পাঠাও"))
        assertEquals(VoiceCommands.Result.Refused, VoiceCommands.parse("ওটিপি বলো"))
        assertEquals(VoiceCommands.Result.Refused, VoiceCommands.parse("password লেখো"))
    }

    @Test
    fun `unknown speech is not guessed`() {
        assertEquals(VoiceCommands.Result.Unknown, VoiceCommands.parse("আজ আবহাওয়া কেমন"))
        assertEquals(VoiceCommands.Result.Unknown, VoiceCommands.parse(""))
    }

    @Test
    fun `english commands also work`() {
        assertEquals(
            VoiceCommands.Result.RunAction("terminal"),
            VoiceCommands.parse("open terminal"),
        )
        assertEquals(
            VoiceCommands.Result.RunAction("volume_up"),
            VoiceCommands.parse("volume up"),
        )
    }
}
