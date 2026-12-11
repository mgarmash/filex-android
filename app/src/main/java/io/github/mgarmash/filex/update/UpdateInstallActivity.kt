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
            val update = container.settingsStore.downloadedUpdate.first()
            val stillUpgrade = update?.let {
                ReleaseCatalog.isVersionNameUpgrade(
                    candidateVersionName = it.versionName,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                )
            } ?: false
            val apk = update?.let { File(it.apkPath) }
            val verification = update?.let { stored ->
                if (!stillUpgrade) {
                    null
                } else {
                    apk?.let { file ->
                        withContext(Dispatchers.IO) {
                            container.apkSignatureVerifier.verifyDownloadedApk(file, stored.versionCode)
                        }
                    }
                }
            }
            when {
                update == null || apk == null || !stillUpgrade || verification != ApkVerificationResult.MATCH -> {
                    if (apk != null) withContext(Dispatchers.IO) { apk.delete() }
                    container.settingsStore.setDownloadedUpdate(null)
                    Toast.makeText(this@UpdateInstallActivity, R.string.update_download_invalid, Toast.LENGTH_LONG).show()
                }
                !UpdateIntents.canRequestPackageInstalls(this@UpdateInstallActivity) -> {
                    runCatching { startActivity(UpdateIntents.unknownAppSourcesIntent(this@UpdateInstallActivity)) }
                }
                else -> {
                    runCatching { startActivity(UpdateIntents.installIntent(this@UpdateInstallActivity, apk)) }
                }
            }
            finish()
        }
    }
}
