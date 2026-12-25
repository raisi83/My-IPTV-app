package com.example.model

/**
 * Safe, credential-free snapshot of app, device, and library state for the About screen.
 * By design, this model never accepts or stores URLs, usernames, or passwords.
 */
data class DiagnosticSnapshot(
    val versionName: String,
    val versionCode: Int,
    val applicationId: String,
    val buildType: String,
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val abis: String,
    val deviceMode: String,
    val sourceType: String,
    val channelCount: Int,
    val groupCount: Int,
    val epgChannelCount: Int,
    val hiddenCategoriesCount: Int,
    val hiddenChannelsCount: Int,
    val playerEngine: String,
    val bufferMode: String,
    val livePreview: String,
    val channelMergeMode: String,
    val language: String,
)

object AboutDiagnostics {

    /** Formats a safe plain-text diagnostics report without any URLs or credentials. */
    fun formatReport(snapshot: DiagnosticSnapshot): String = buildString {
        appendLine("My IPTV Diagnostics")
        appendLine("Version: ${snapshot.versionName} (${snapshot.versionCode})")
        appendLine("App ID: ${snapshot.applicationId}")
        appendLine("Build: ${snapshot.buildType}")
        appendLine("Device: ${snapshot.manufacturer} ${snapshot.model}".trim())
        appendLine("Android: ${snapshot.androidRelease} (API ${snapshot.sdkInt})")
        appendLine("ABIs: ${snapshot.abis.ifBlank { "unknown" }}")
        appendLine("Form factor: ${snapshot.deviceMode}")
        appendLine("Source type: ${snapshot.sourceType}")
        appendLine("Channels: ${snapshot.channelCount}")
        appendLine("Groups: ${snapshot.groupCount}")
        appendLine("EPG channels: ${snapshot.epgChannelCount}")
        appendLine("Hidden categories: ${snapshot.hiddenCategoriesCount}")
        appendLine("Hidden channels: ${snapshot.hiddenChannelsCount}")
        appendLine("Player engine: ${snapshot.playerEngine}")
        appendLine("Buffer: ${snapshot.bufferMode}")
        appendLine("Live preview: ${snapshot.livePreview}")
        appendLine("Channel merge: ${snapshot.channelMergeMode}")
        append("Language: ${snapshot.language}")
    }
}
