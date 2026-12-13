package com.avtgelt.marmaroty.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding

class RequestPermissionActivity : AppCompatActivity() {

    private val PERMISSION_REQUEST_CODE = 101
    private var illustrationPlayer: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_request_permission)
        applyTopSystemBarPadding()

        val btnGrant = findViewById<Button>(R.id.btnGrant)
        btnGrant.setOnClickListener {
            requestLocationPermission()
        }

        illustrationPlayer = ExoPlayer.Builder(this).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://$packageName/${R.raw.transportationwarning}"))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
            playWhenReady = true
        }
        findViewById<PlayerView>(R.id.illustration).player = illustrationPlayer
    }

    override fun onDestroy() {
        illustrationPlayer?.release()
        illustrationPlayer = null
        super.onDestroy()
    }

    private fun requestLocationPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            PERMISSION_REQUEST_CODE
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // İzin verildi, bir önceki aktiviteye olumlu sonuç dön
                setResult(RESULT_OK)
            } else {
                // İzin reddedildi, olumsuz sonuç dön
                setResult(RESULT_CANCELED)
            }
            finish() // Aktiviteyi kapat
        }
    }
}
