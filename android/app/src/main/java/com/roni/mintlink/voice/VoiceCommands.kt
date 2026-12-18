package com.roni.mintlink.voice

/**
 * Bangla (and English) voice-command parsing. Pure JVM code, unit-tested.
 *
 * Safety rules baked in here:
 *  - sleep / restart / shutdown always come back as [NeedsConfirmation];
 *  - anything about money, OTP, PIN or passwords is refused outright;
 *  - unknown speech is never guessed into an action.
 */
object VoiceCommands {

    sealed interface Result {
        /** Run this receiver action immediately. */
        data class RunAction(val name: String) : Result

        /** Ask the user first, then run with confirm=true. */
        data class NeedsConfirmation(val name: String) : Result

        /** Type this text on the laptop. */
        data class TypeText(val text: String) : Result

        /** Send a key combination, e.g. "ctrl+c". */
        data class SendKey(val combo: String) : Result

        /** Understood as a request we must not automate. */
        data object Refused : Result

        /** Not a known command. */
        data object Unknown : Result
    }

    private val refusedWords = listOf(
        "বিকাশ", "নগদ", "রকেট", "টাকা পাঠা", "পেমেন্ট", "otp", "ওটিপি",
        "pin", "পিন", "password", "পাসওয়ার্ড", "পাসওয়ার্ড", "ব্যাংক",
        "bkash", "nagad", "rocket", "payment", "send money",
    )

    private val dictationPrefixes = listOf(
        "লেখো", "লিখো", "টাইপ করো", "লিখে দাও", "write", "type",
    )

    /** Ordered: first match wins, so specific phrases come first. */
    private val commandTable: List<Pair<List<String>, Result>> = listOf(
        listOf("শাটডাউন", "বন্ধ করে দাও", "ল্যাপটপ বন্ধ", "shutdown", "shut down") to
            Result.NeedsConfirmation("shutdown"),
        listOf("রিস্টার্ট", "restart", "আবার চালু") to Result.NeedsConfirmation("restart"),
        listOf("ঘুম", "sleep", "স্লিপ") to Result.NeedsConfirmation("sleep"),
        listOf("টার্মিনাল", "terminal") to Result.RunAction("terminal"),
        listOf("ব্রাউজার", "browser", "ক্রোম", "chrome") to Result.RunAction("browser"),
        listOf("ফাইল", "files", "file manager", "ফোল্ডার") to Result.RunAction("files"),
        listOf("স্ক্রিনশট", "screenshot", "ছবি তোলো", "ছবি নাও") to Result.RunAction("screenshot"),
        listOf("ভলিউম বাড়া", "শব্দ বাড়া", "volume up", "আওয়াজ বাড়া", "আওয়াজ বাড়া") to
            Result.RunAction("volume_up"),
        listOf("ভলিউম কমা", "শব্দ কমা", "volume down", "আওয়াজ কমা", "আওয়াজ কমা") to
            Result.RunAction("volume_down"),
        listOf("শব্দ বন্ধ", "মিউট", "mute", "চুপ করো") to Result.RunAction("mute"),
        listOf("আলো বাড়া", "উজ্জ্বলতা বাড়া", "brightness up") to
            Result.RunAction("brightness_up"),
        listOf("আলো কমা", "উজ্জ্বলতা কমা", "brightness down") to
            Result.RunAction("brightness_down"),
        listOf("পরের গান", "next", "পরেরটা") to Result.RunAction("media_next"),
        listOf("আগের গান", "previous", "আগেরটা") to Result.RunAction("media_prev"),
        listOf("গান চালা", "গান বাজা", "play", "চালাও", "থামাও", "pause", "পজ") to
            Result.RunAction("media_play"),
        listOf("লক করো", "লক", "lock") to Result.RunAction("lock"),
        listOf("কপি করো", "copy") to Result.SendKey("ctrl+c"),
        listOf("পেস্ট করো", "paste") to Result.SendKey("ctrl+v"),
        listOf("এন্টার", "enter") to Result.SendKey("Return"),
        listOf("পরের ট্যাব", "next tab") to Result.SendKey("ctrl+Tab"),
        listOf("আগের ট্যাব", "previous tab") to Result.SendKey("ctrl+shift+Tab"),
        listOf("উইন্ডো বদলাও", "switch window") to Result.SendKey("alt+Tab"),
    )

    fun parse(rawSpeech: String): Result {
        val speech = rawSpeech.trim().lowercase()
        if (speech.isEmpty()) return Result.Unknown

        if (refusedWords.any { speech.contains(it) }) return Result.Refused

        for (prefix in dictationPrefixes) {
            if (speech.startsWith(prefix)) {
                val rest = rawSpeech.trim().substring(prefix.length).trim()
                    .trimStart(':', '：', ' ')
                if (rest.isNotEmpty()) return Result.TypeText(rest)
                return Result.Unknown
            }
        }

        for ((phrases, result) in commandTable) {
            if (phrases.any { speech.contains(it) }) return result
        }
        return Result.Unknown
    }

    /** Example phrases shown in the app and the Bangla guide. */
    val examples: List<String> = listOf(
        "টার্মিনাল খোলো",
        "ব্রাউজার খোলো",
        "ফাইল খোলো",
        "স্ক্রিনশট নাও",
        "ভলিউম বাড়াও",
        "ভলিউম কমাও",
        "শব্দ বন্ধ করো",
        "আলো বাড়াও",
        "গান চালাও",
        "পরের গান",
        "লক করো",
        "লেখো আসসালামু আলাইকুম",
    )
}
