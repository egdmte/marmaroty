package com.avtgelt.marmaroty.util

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi

class ScreenshotDetector(private val activity: Activity) {

    interface Listener {
        fun onScreenshotDetected(uri: Uri?)
    }

    var listener: Listener? = null

    // For API 34+
    private var screenCaptureCallback: Any? = null // Using Any to avoid ClassNotFound on older APIs

    fun start() {
        if (Build.VERSION.SDK_INT >= 34) {
            registerScreenCaptureCallback()
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= 34) {
             unregisterScreenCaptureCallback()
        }
    }

    @RequiresApi(34)
    private fun registerScreenCaptureCallback() {
        try {
            val callback = Activity.ScreenCaptureCallback {
                listener?.onScreenshotDetected(null)
            }
            screenCaptureCallback = callback
            activity.registerScreenCaptureCallback(activity.mainExecutor, callback)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @RequiresApi(34)
    private fun unregisterScreenCaptureCallback() {
        try {
            (screenCaptureCallback as? Activity.ScreenCaptureCallback)?.let {
                activity.unregisterScreenCaptureCallback(it)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
