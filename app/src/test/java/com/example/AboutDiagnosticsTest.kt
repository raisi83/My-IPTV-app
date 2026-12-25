package com.example

import com.example.model.AboutDiagnostics
import com.example.model.DiagnosticSnapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutDiagnosticsTest {

    @Test
    fun formatReport_containsSafeVersionDeviceAndLibraryFields() {
        val snapshot = DiagnosticSnapshot(
            versionName = "1.0",
            versionCode = 1,
            applicationId = "com.aistudio.myiptv.qxvmpz",
            buildType = "debug",
            manufacturer = "Acme",
            model = "TV Box",
            androidRelease = "14",
            sdkInt = 34,
            abis = "arm64-v8a",
            deviceMode = "Android TV",
            sourceType = "Xtream",
            channelCount = 120,
            groupCount = 8,
            epgChannelCount = 95,
            hiddenCategoriesCount = 1,
            hiddenChannelsCount = 3,
            playerEngine = "ExoPlayer",
            bufferMode = "Normal",
            livePreview = "Enabled",
            channelMergeMode = "Automatic merge",
            language = "English",
        )

        val report = AboutDiagnostics.formatReport(snapshot)

        assertTrue(report.contains("Version: 1.0 (1)"))
        assertTrue(report.contains("App ID: com.aistudio.myiptv.qxvmpz"))
        assertTrue(report.contains("Device: Acme TV Box"))
        assertTrue(report.contains("Android: 14 (API 34)"))
        assertTrue(report.contains("Source type: Xtream"))
        assertTrue(report.contains("Channels: 120"))
        assertTrue(report.contains("Groups: 8"))
        assertTrue(report.contains("EPG channels: 95"))
        assertTrue(report.contains("Hidden categories: 1"))
        assertTrue(report.contains("Hidden channels: 3"))
        assertTrue(report.contains("Player engine: ExoPlayer"))
        assertTrue(report.contains("Buffer: Normal"))
        assertFalse(report.contains("http://"))
        assertFalse(report.contains("https://"))
        assertFalse(report.contains("password", ignoreCase = true))
        assertFalse(report.contains("username", ignoreCase = true))
    }
}
