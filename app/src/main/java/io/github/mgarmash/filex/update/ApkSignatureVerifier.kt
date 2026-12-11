package io.github.mgarmash.filex.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

enum class ApkVerificationResult {
    MATCH,
    PACKAGE_MISMATCH,
    SIGNATURE_MISMATCH,
    VERSION_MISMATCH,
    UNREADABLE,
}

open class ApkSignatureVerifier(
    private val context: Context,
) {
    open fun verifyDownloadedApk(apk: File, expectedVersionCode: Int? = null): ApkVerificationResult {
        if (!apk.isFile) return ApkVerificationResult.UNREADABLE
        val packageManager = context.packageManager
        val archive = getPackageArchiveInfo(packageManager, apk.absolutePath) ?: return ApkVerificationResult.UNREADABLE
        if (archive.packageName != context.packageName) return ApkVerificationResult.PACKAGE_MISMATCH
        val installed = getInstalledPackageInfo(packageManager) ?: return ApkVerificationResult.UNREADABLE
        val archiveVersionCode = longVersionCode(archive)
        if (archiveVersionCode < longVersionCode(installed)) return ApkVerificationResult.VERSION_MISMATCH
        if (expectedVersionCode != null && archiveVersionCode != expectedVersionCode.toLong()) {
            return ApkVerificationResult.VERSION_MISMATCH
        }
        val archiveSigners = signerDigests(archive)
        val installedSigners = signerDigests(installed)
        if (archiveSigners.isEmpty() || installedSigners.isEmpty()) return ApkVerificationResult.UNREADABLE
        return if (archiveSigners == installedSigners) {
            ApkVerificationResult.MATCH
        } else {
            ApkVerificationResult.SIGNATURE_MISMATCH
        }
    }

    private fun getPackageArchiveInfo(packageManager: PackageManager, path: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(
                path,
                PackageManager.PackageInfoFlags.of((PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES).toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= 28) {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    private fun getInstalledPackageInfo(packageManager: PackageManager): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of((PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES).toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= 28) {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    private fun longVersionCode(packageInfo: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

    private fun signerDigests(packageInfo: PackageInfo): Set<String> {
        val signingInfoSignatures = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            emptyList()
        }
        @Suppress("DEPRECATION")
        val signatures = signingInfoSignatures.ifEmpty { packageInfo.signatures?.toList().orEmpty() }
        return signatures.map { signature ->
            sha256Hex(signature.toByteArray())
        }.toSet()
    }

    companion object {
        internal fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { byte -> "%02x".format(byte) }
        }
    }
}
