package com.avtgelt.marmaroty.util

import android.content.Context
import android.os.Build
import android.os.Debug
import android.provider.Settings
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import java.io.File

object SecurityUtils {

    fun isRooted(): Boolean {
        val buildTags = Build.TAGS
        if (buildTags != null && buildTags.contains("test-keys")) {
            return true
        }

        val paths = arrayOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/su/bin/su"
        )
        for (path in paths) {
            if (File(path).exists()) return true
        }

        return false
    }

    fun isDebuggerAttached(): Boolean {
        return Debug.isDebuggerConnected()
    }

    fun isAdbEnabled(context: Context): Boolean {
        return Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) != 0
    }

    fun isPlayServicesAvailable(context: Context): Boolean {
        val googleApiAvailability = GoogleApiAvailability.getInstance()
        val resultCode = googleApiAvailability.isGooglePlayServicesAvailable(context)
        return resultCode == ConnectionResult.SUCCESS
    }

    fun isDenylistActive(): Boolean {
        // Zygisk/Magisk often creates specific files or mounts
        val denylistPaths = arrayOf(
            "/data/adb/magisk",
            "/data/adb/zygisk",
            "/sbin/.magisk/",
            "/data/adb/magisk.db"
        )
        for (path in denylistPaths) {
            if (File(path).exists()) return true
        }
        return false
    }

    fun isMockLocationEnabled(context: Context): Boolean {
        // Modern check for mock locations
        return try {
            Settings.Secure.getString(context.contentResolver, "mock_location") != "0"
        } catch (e: Exception) {
            false
        }
    }

    fun isInstalledFromPlayStore(context: Context): Boolean {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
        
        // "com.android.vending" is the package name for the Google Play Store
        // We also allow null or empty for Debug builds so we can still test
        return installer == "com.android.vending" || (installer == null && Debug.isDebuggerConnected())
    }
}
