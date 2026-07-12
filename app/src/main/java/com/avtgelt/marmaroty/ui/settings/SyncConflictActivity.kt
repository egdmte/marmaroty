package com.avtgelt.marmaroty.ui.settings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.SyncManager

class SyncConflictActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sync_conflict)
        applyTopSystemBarPadding()

        val btnKeepLocal = findViewById<Button>(R.id.btnKeepLocal)
        val btnKeepRemote = findViewById<Button>(R.id.btnKeepRemote)

        btnKeepLocal.setOnClickListener {
            setResultAndFinish(SyncManager.SyncResolution.KEEP_LOCAL)
        }

        btnKeepRemote.setOnClickListener {
            setResultAndFinish(SyncManager.SyncResolution.KEEP_REMOTE)
        }
    }

    private fun setResultAndFinish(resolution: SyncManager.SyncResolution) {
        val resultIntent = Intent()
        resultIntent.putExtra("resolution", resolution.name)
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }
}
