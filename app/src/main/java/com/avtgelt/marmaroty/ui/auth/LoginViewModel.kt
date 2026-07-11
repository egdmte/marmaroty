package com.avtgelt.marmaroty.ui.auth

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.FirebaseAuthManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

class LoginViewModel(application: Application) : AndroidViewModel(application) {

    private val authManager = FirebaseAuthManager(application)
    private val avarIdRepo = AvarIdRepository(application)

    private val _loginState = MutableLiveData<LoginState>()
    val loginState: LiveData<LoginState> = _loginState

    // ─── Google Sign-In ───────────────────────────────────────────────────────

    fun getGoogleSignInIntent(): Intent = authManager.getSignInIntent()

    fun handleGoogleSignInResult(data: Intent?) {
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        try {
            val account = task.getResult(ApiException::class.java)
            if (account != null && account.idToken != null) {
                firebaseAuthWithGoogle(account.idToken!!)
            } else {
                _loginState.value = LoginState.Error(getApplication<Application>().getString(R.string.login_error_no_token))
            }
        } catch (e: ApiException) {
            when (e.statusCode) {
                12501 -> _loginState.value = LoginState.Error(getApplication<Application>().getString(R.string.login_error_cancelled))
                12500 -> _loginState.value = LoginState.Error(getApplication<Application>().getString(R.string.login_error_play_services_outdated))
                else -> _loginState.value = LoginState.Error(getApplication<Application>().getString(R.string.login_error_generic_format, e.localizedMessage ?: e.toString()))
            }
        }
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        _loginState.value = LoginState.Loading
        viewModelScope.launch {
            val user = authManager.firebaseAuthWithGoogle(idToken)
            _loginState.value = if (user != null) {
                LoginState.Success(user)
            } else {
                LoginState.Error(getApplication<Application>().getString(R.string.login_error_firebase_auth_failed))
            }
        }
    }

    // ─── Avar ID Password Flow ────────────────────────────────────────────────

    fun signInWithAvarId(email: String, password: String) {
        // REMOVED: Insecure password bridging through Firebase was removed.
        // Avar ID login now happens via WebLoginActivity instead.
        _loginState.value = LoginState.Error(getApplication<Application>().getString(R.string.login_error_use_avarid_button))
    }
}

sealed class LoginState {
    object Idle : LoginState()
    object Loading : LoginState()
    data class Success(val user: FirebaseUser) : LoginState()
    data class AvarIdOnly(val user: AvarIdRepository.AvarIdUser) : LoginState()
    data class Error(val message: String) : LoginState()
}
