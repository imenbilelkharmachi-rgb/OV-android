package com.ovigest.feature.screenstreaming.net

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/** Taille réelle de l'écran (bornes des gestes GLOBAL + résolution de capture). */
object ScreenMetrics {

    fun size(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java) ?: return 0 to 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }
}