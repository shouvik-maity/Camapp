package com.yourapp.hiddencam.data

import java.io.InputStream
import java.util.Locale

object Signatures {
    private val defaults = listOf(
        "^ipc",
        "^hd-",
        "\\bcam\\b",
        "cam[-_]?\\d",
        "ipcam",
        "^yi-",
        "tuya",
        "smartlife",
        "ezviz",
        "v380",
        "icsee",
        "wifi_cam",
        "^dahua",
        "^hikvision",
    )

    @Volatile
    private var patterns = defaults

    fun defaultPatterns(): List<String> = patterns.toList()

    fun loadPatterns(input: InputStream) {
        val text = input.bufferedReader().use { it.readText() }
        val patternArray = Regex("\"patterns\"\\s*:\\s*\\[([^]]*)]", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1)
            ?: return
        val parsed = Regex("\"([^\"]+)\"")
            .findAll(patternArray)
            .map { it.groupValues[1].replace("\\\\", "\\") }
            .toList()
        if (parsed.isNotEmpty()) patterns = parsed
    }

    fun patternWeight(ssid: String): Int {
        val cleaned = normalize(ssid)
        if (cleaned.isEmpty()) return 0
        return if (patterns.any { pattern -> Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(cleaned) }) 25 else 0
    }

    fun matchesCameraPattern(ssid: String): Boolean = patternWeight(ssid) > 0

    fun parsePatterns(input: InputStream): List<String> {
        val text = input.bufferedReader().use { it.readText() }
        return Regex("\"([^\"]+)\"")
            .findAll(text)
            .map { it.groupValues[1].replace("\\\\", "\\") }
            .toList()
            .ifEmpty { defaults }
    }

    private fun normalize(ssid: String): String = ssid.trim().lowercase(Locale.US)
}
