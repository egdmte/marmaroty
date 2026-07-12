package com.avtgelt.marmaroty.ui.main

import android.app.Activity
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.google.android.material.button.MaterialButton

class AnalyticsConsentActivity : AppCompatActivity() {

    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_analytics_consent)
        applyTopSystemBarPadding()

        // Using same ViewModel as MainFragment to share consent logic
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        findViewById<View>(R.id.btnBack).setOnClickListener {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }

        findViewById<MaterialButton>(R.id.btnAccept).setOnClickListener {
            viewModel.setAnalyticsConsent(true)
            setResult(Activity.RESULT_OK)
            finish()
        }

        findViewById<MaterialButton>(R.id.btnDeny).setOnClickListener {
            viewModel.setAnalyticsConsent(false)
            setResult(Activity.RESULT_CANCELED)
            finish()
        }
    }
}
