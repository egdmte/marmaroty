package com.avtgelt.marmaroty.ui.auth

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.AvarIdRepository

class LoginActivity : AppCompatActivity() {

    private val avarIdRepo by lazy { AvarIdRepository(applicationContext) }

    // WebLoginActivity handles the actual login (Avar ID password, and
    // linking a Google-signed-in account) inside a WebView loading the
    // real Marmarotay web login page. This activity just launches it and
    // reacts to the result.
    private val webLoginLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val user = avarIdRepo.getSavedUser()
                val name = user?.displayName?.takeIf { it.isNotBlank() }
                    ?: user?.email
                    ?: getString(R.string.msg_welcome_generic)
                Toast.makeText(
                    this,
                    getString(R.string.msg_welcome_user, name),
                    Toast.LENGTH_SHORT
                ).show()
                setResult(RESULT_OK)
                finish()
            }
            // RESULT_CANCELED: user backed out of the web login, just stay on this screen.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        applyTopSystemBarPadding()

        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnBack = findViewById<View>(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        btnLogin.setOnClickListener {
            webLoginLauncher.launch(
                android.content.Intent(this, WebLoginActivity::class.java)
            )
        }
    }
}
