package app.lawnchair.anim

import android.app.ActivityOptions
import android.os.Build
import android.window.SplashScreen
import androidx.annotation.RequiresApi
import com.android.launcher3.Utilities

/**
 * Isolates API 33+ [SplashScreen] constants and [ActivityOptions.setSplashScreenStyle] calls
 * into a dedicated class so Android 8 (API 26–27) class verification never resolves `android.window.SplashScreen`.
 */
object SplashScreenCompat {

    const val STYLE_UNDEFINED: Int = -1

    @JvmStatic
    fun getIconSplashStyle(): Int = if (Utilities.ATLEAST_T) {
        Api33Impl.styleIcon()
    } else {
        STYLE_UNDEFINED
    }

    @JvmStatic
    fun getSolidColorSplashStyle(): Int = if (Utilities.ATLEAST_T) {
        Api33Impl.styleSolidColor()
    } else {
        STYLE_UNDEFINED
    }

    @JvmStatic
    fun setSplashScreenStyle(options: ActivityOptions, useIconStyle: Boolean) {
        if (Utilities.ATLEAST_T) {
            Api33Impl.applySplashScreenStyle(options, useIconStyle)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33Impl {
        fun styleIcon(): Int = SplashScreen.SPLASH_SCREEN_STYLE_ICON

        fun styleSolidColor(): Int = SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR

        fun applySplashScreenStyle(options: ActivityOptions, useIconStyle: Boolean) {
            options.setSplashScreenStyle(
                if (useIconStyle) {
                    SplashScreen.SPLASH_SCREEN_STYLE_ICON
                } else {
                    SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR
                },
            )
        }
    }
}
