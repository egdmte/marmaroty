package com.avtgelt.marmaroty.ui.main

import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.util.CryptoManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class PrivacyVaultSetupActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_privacy_vault_setup)
        applyTopSystemBarPadding()

        val etPassphrase = findViewById<TextInputEditText>(R.id.etPassphrase)
        val etConfirm = findViewById<TextInputEditText>(R.id.etConfirm)
        val btnCreate = findViewById<MaterialButton>(R.id.btnCreateVault)
        val loading = findViewById<View>(R.id.loadingIndicator)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        btnCreate.setOnClickListener {
            val pass = etPassphrase.text.toString()
            val conf = etConfirm.text.toString()

            if (pass.length < 6) {
                Toast.makeText(this, getString(R.string.vault_error_password_too_short), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (pass != conf) {
                Toast.makeText(this, getString(R.string.vault_error_password_mismatch), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            createVault(pass, btnCreate, loading)
        }
    }

    private fun createVault(passphrase: String, btn: View, loading: View) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        
        btn.isEnabled = false
        loading.visibility = View.VISIBLE

        lifecycleScope.launch(Dispatchers.Default) {
            try {
                // 1. Generate Salt
                val salt = CryptoManager.generateSalt()
                
                // 2. Derive Master Key (This is the heavy lifting)
                val masterKey = CryptoManager.deriveKey(passphrase, salt)
                
                // 3. Create Verification String (VAULT_OPEN)
                val encryptedVerification = CryptoManager.encrypt("VAULT_OPEN", masterKey)
                
                // 4. Prepare Firebase Data
                val vaultData = mapOf(
                    "salt" to Base64.encodeToString(salt, Base64.NO_WRAP),
                    "verification" to encryptedVerification,
                    "created_at" to System.currentTimeMillis()
                )

                // 5. Upload to Firestore
                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(user.uid)
                    .update("e2ee_vault", vaultData)
                    .await()

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PrivacyVaultSetupActivity, getString(R.string.vault_created_success), Toast.LENGTH_LONG).show()
                    finish()
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    btn.isEnabled = true
                    loading.visibility = View.GONE
                    Toast.makeText(this@PrivacyVaultSetupActivity, getString(R.string.vault_creation_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
