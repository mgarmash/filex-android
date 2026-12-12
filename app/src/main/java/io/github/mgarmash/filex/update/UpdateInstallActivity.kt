package io.github.mgarmash.filex.update

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.mgarmash.filex.BuildConfig
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Re-verifies the downloaded APK immediately before handing it to the system installer. */
class UpdateInstallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as FilexApp).container
        lifecycleScope.launch {
            val stateManager = container.downloadedUpdateStateManager
            val update = container.settingsStore.downloadedUpdate.first()
            val stillUpgrade = update?.let {
                ReleaseCatalog.isVersionNameUpgrade(
                    candidateVersionName = it.versionName,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                )
            } ?: false
            val apk = update?.let { File(it.apkPath) }
            val fileExists = apk?.let { file ->
                withContext(Dispatchers.IO) { file.isFile }
            } ?: false
            val verification = if (update != null && apk != null && stillUpgrade && fileExists) {
                withContext(Dispatchers.IO) {
                    container.apkSignatureVerifier.verifyDownloadedApk(apk, update.versionCode)
                }
            } else {
                null
            }
            if (update != null && stillUpgrade && fileExists && verification == ApkVerificationResult.MATCH) {
                stateManager.logInstallVerificationPassed(update, source = "install-activity")
            }
            when {
                update == null || apk == null -> Unit
                !stillUpgrade -> {
                    withContext(Dispatchers.IO) { stateManager.discardAsNoLongerUpgrade(update) }
                    Toast.makeText(this@UpdateInstallActivity, R.string.update_up_to_date, Toast.LENGTH_SHORT).show()
                }
                !fileExists || verification != ApkVerificationResult.MATCH -> {
                    withContext(Dispatchers.IO) {
                        stateManager.discardInvalid(
                            update = update,
                            verification = verification,
                            fileExists = fileExists,
                            source = "install-activity",
                        )
                    }
                    Toast.makeText(this@UpdateInstallActivity, R.string.update_download_invalid, Toast.LENGTH_LONG).show()
                }
                !UpdateIntents.canRequestPackageInstalls(this@UpdateInstallActivity) -> {
                    runCatching { startActivity(UpdateIntents.unknownAppSourcesIntent(this@UpdateInstallActivity)) }
                }
                else -> {
                    runCatching { startActivity(UpdateIntents.installIntent(this@UpdateInstallActivity, apk)) }
                        .onFailure {
                            Toast.makeText(this@UpdateInstallActivity, R.string.update_installer_unavailable, Toast.LENGTH_LONG).show()
                        }
                }
            }
            finish()
        }
    }
}
