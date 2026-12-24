package com.example

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.ViewCompat
import com.example.storage.LocaleHelper
import com.example.ui.player.LocalIsInPipMode
import com.example.ui.player.LocalPipPlaybackState
import com.example.ui.player.PipPlaybackStateHolder
import com.example.ui.player.enterPlayerPip
import com.example.ui.theme.MyIptvTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var isInPipModeState by mutableStateOf(false)
    private val pipPlaybackState = PipPlaybackStateHolder()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val locale = resources.configuration.locales.get(0) ?: Locale.getDefault()
        val isRtl = android.text.TextUtils.getLayoutDirectionFromLocale(locale) == ViewCompat.LAYOUT_DIRECTION_RTL
        window.decorView.layoutDirection = if (isRtl) {
            android.view.View.LAYOUT_DIRECTION_RTL
        } else {
            android.view.View.LAYOUT_DIRECTION_LTR
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalIsInPipMode provides isInPipModeState,
                LocalPipPlaybackState provides pipPlaybackState,
            ) {
                MyIptvTheme {
                    MyIptvApp()
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pipPlaybackState.isVideoActive) {
            enterPlayerPip(this)
        }
    }
}
