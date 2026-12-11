package io.github.mgarmash.filex

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import io.github.mgarmash.filex.data.repo.AuthResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AuthCallbackActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = intent.data?.getQueryParameter("state")
        val code = intent.data?.getQueryParameter("code")
        val container = (application as FilexApp).container

        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )

        if (state.isNullOrEmpty() || code.isNullOrEmpty()) {
            toast(R.string.sign_in_link_expired)
        } else {
            container.applicationScope.launch {
                val result = container.accountRepository.completeBrowserSignIn(state, code)
                val message = when (result) {
                    is AuthResult.Success -> null
                    AuthResult.StateMismatch, AuthResult.AttemptExpired -> R.string.sign_in_link_expired
                    AuthResult.TokenRejected -> R.string.token_rejected
                    AuthResult.DifferentUser -> R.string.different_user_reauth_refused
                    AuthResult.DuplicateAccount -> R.string.duplicate_account_error
                    else -> R.string.sign_in_failed
                }
                if (message != null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        finish()
    }

    private fun toast(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
