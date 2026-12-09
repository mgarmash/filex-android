package io.github.mgarmash.filex.ui.onboarding

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.repo.AccountRepository
import io.github.mgarmash.filex.data.repo.AuthResult
import io.github.mgarmash.filex.data.repo.ServerCheckErrorKind
import io.github.mgarmash.filex.data.repo.ServerCheckFailure
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerInfo

private const val INSTALL_CERTIFICATES_URL =
    "https://github.com/mgarmash/filex-android/blob/main/docs/INSTALL.md#private-ca-or-self-signed-certificates"

@Composable
fun OnboardingScreen(
    repository: AccountRepository,
    reauth: Boolean,
    reauthAccountId: AccountId? = null,
    onAuthenticated: ((AccountId) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory(repository, reauth, reauthAccountId))
    val state = viewModel.uiState
    val context = LocalContext.current

    LaunchedEffect(state.authSucceeded) {
        if (state.authSucceeded) state.authenticatedAccountId?.let { onAuthenticated?.invoke(it) }
    }

    LaunchedEffect(state.browserUrlToOpen) {
        val url = state.browserUrlToOpen ?: return@LaunchedEffect
        viewModel.consumeBrowserUrl()
        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
        )
        when (state.step) {
            OnboardingStep.SERVER -> ServerStepContent(
                serverUrl = state.serverUrlInput,
                checking = state.checkingServer,
                error = state.serverError,
                onServerUrlChange = viewModel::updateServerUrl,
                onContinue = viewModel::continueServer,
                modifier = Modifier.padding(top = 32.dp),
            )
            OnboardingStep.SIGN_IN -> SignInStepContent(
                reauth = reauth,
                serverUrl = state.checkedServerUrl.orEmpty(),
                serverInfo = state.serverInfo,
                oldServerWarning = state.oldServerWarning,
                signingIn = state.signingIn,
                authError = state.authError,
                onBrowserSignIn = viewModel::startBrowserSignIn,
                onToken = viewModel::submitToken,
                onBack = viewModel::backToServerStep,
                modifier = Modifier.padding(top = 32.dp),
            )
            OnboardingStep.WAITING_FOR_BROWSER -> WaitingForBrowserContent(
                signingIn = state.signingIn,
                authError = state.authError,
                onCode = viewModel::submitManualCode,
                onCancel = viewModel::cancelBrowserSignIn,
                modifier = Modifier.padding(top = 32.dp),
            )
        }
    }
}

@Composable
fun ServerStepContent(
    serverUrl: String,
    checking: Boolean,
    error: ServerCheckFailure?,
    onServerUrlChange: (String) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.onboarding_server_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.onboarding_server_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text(stringResource(R.string.server_url_label)) },
            placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
            singleLine = true,
            enabled = !checking,
            colors = onboardingTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onContinue() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .testTag("server_url_field"),
        )
        if (error != null) {
            ServerErrorText(error, modifier = Modifier.padding(top = 12.dp))
        }
        Button(
            onClick = onContinue,
            enabled = !checking && serverUrl.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .testTag("server_continue_button"),
        ) {
            if (checking) {
                ButtonProgressIndicator()
            } else {
                Text(stringResource(R.string.continue_button))
            }
        }
    }
}

@Composable
private fun onboardingTextFieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun ButtonProgressIndicator() {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
    )
}

@Composable
private fun SignInStepContent(
    reauth: Boolean,
    serverUrl: String,
    serverInfo: ServerInfo?,
    oldServerWarning: Boolean,
    signingIn: Boolean,
    authError: AuthResult?,
    onBrowserSignIn: () -> Unit,
    onToken: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showTokenEntry by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var tokenVisible by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(if (reauth) R.string.reauth_title else R.string.sign_in_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        ServerSummaryCard(
            serverUrl = serverUrl,
            serverInfo = serverInfo,
            oldServerWarning = oldServerWarning,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (authError != null) {
            AuthErrorText(authError, modifier = Modifier.padding(top = 12.dp))
        }
        Button(
            onClick = onBrowserSignIn,
            enabled = !signingIn && serverUrl.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
        ) {
            Text(stringResource(R.string.sign_in_with_browser))
        }
        OutlinedButton(
            onClick = { showTokenEntry = !showTokenEntry },
            enabled = !signingIn,
            border = BorderStroke(
                1.dp,
                if (signingIn) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            Text(stringResource(R.string.use_api_token))
        }
        if (showTokenEntry) {
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text(stringResource(R.string.api_token_label)) },
                singleLine = true,
                visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { tokenVisible = !tokenVisible }) {
                        Icon(
                            imageVector = if (tokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = stringResource(
                                if (tokenVisible) R.string.hide_token else R.string.show_token,
                            ),
                        )
                    }
                },
                enabled = !signingIn,
                colors = onboardingTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            )
            Button(
                onClick = { onToken(token) },
                enabled = !signingIn && token.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                if (signingIn) {
                    ButtonProgressIndicator()
                } else {
                    Text(stringResource(R.string.validate_token))
                }
            }
        }
        if (!reauth) {
            TextButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 16.dp),
            ) {
                Text(stringResource(R.string.change_server))
            }
        }
    }
}

@Composable
private fun WaitingForBrowserContent(
    signingIn: Boolean,
    authError: AuthResult?,
    onCode: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var code by remember { mutableStateOf("") }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.waiting_for_browser_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.waiting_for_browser_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (authError != null) {
            AuthErrorText(authError, modifier = Modifier.padding(top = 12.dp))
        }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.trim() },
            label = { Text(stringResource(R.string.manual_code_label)) },
            singleLine = true,
            enabled = !signingIn,
            colors = onboardingTextFieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onCode(code) }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
        )
        Button(
            onClick = { onCode(code) },
            enabled = !signingIn && code.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        ) {
            if (signingIn) {
                ButtonProgressIndicator()
            } else {
                Text(stringResource(R.string.enter_code))
            }
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 16.dp),
        ) {
            Text(stringResource(R.string.cancel_sign_in))
        }
    }
}

@Composable
private fun ServerSummaryCard(
    serverUrl: String,
    serverInfo: ServerInfo?,
    oldServerWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(serverUrl, style = MaterialTheme.typography.bodyMedium)
            if (serverInfo != null) {
                Text(
                    text = stringResource(
                        R.string.server_version_format,
                        serverInfo.release.ifBlank { serverInfo.version },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (oldServerWarning) {
                Text(
                    text = stringResource(R.string.old_server_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AuthErrorText(result: AuthResult, modifier: Modifier = Modifier) {
    when (result) {
        AuthResult.TokenRejected -> ErrorText(stringResource(R.string.token_rejected), modifier)
        AuthResult.DifferentUser -> ErrorText(stringResource(R.string.different_user_reauth_refused), modifier)
        AuthResult.DuplicateAccount -> ErrorText(stringResource(R.string.duplicate_account_error), modifier)
        AuthResult.StateMismatch, AuthResult.AttemptExpired -> ErrorText(stringResource(R.string.sign_in_link_expired), modifier)
        is AuthResult.ServerCheckFailed -> ServerErrorText(result.failure, modifier)
        else -> ErrorText(stringResource(R.string.sign_in_failed), modifier)
    }
}

@Composable
private fun ServerErrorText(error: ServerCheckFailure, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        val text = when (error.kind) {
            ServerCheckErrorKind.INVALID_URL -> stringResource(R.string.server_error_invalid_url)
            ServerCheckErrorKind.UNREACHABLE -> stringResource(R.string.server_error_unreachable, error.serverUrl)
            ServerCheckErrorKind.TLS -> stringResource(
                R.string.server_error_tls,
                error.tlsIssuer ?: stringResource(R.string.unknown_certificate_issuer),
            )
            ServerCheckErrorKind.NOT_FILEX -> stringResource(R.string.server_error_not_filex)
        }
        ErrorText(text, Modifier.testTag("server_error"))
        if (error.kind == ServerCheckErrorKind.TLS) {
            val uriHandler = LocalUriHandler.current
            TextButton(onClick = { uriHandler.openUri(INSTALL_CERTIFICATES_URL) }) {
                Text(stringResource(R.string.certificate_help_link))
            }
        }
    }
}

@Composable
private fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}
