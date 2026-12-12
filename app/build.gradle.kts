plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.licensee)
}

val filexVersion = providers.gradleProperty("filexVersion")
    .orElse(libs.versions.filexVersionDefault.get())
    .get()
val filexVersionCode = run {
    val numericPart = filexVersion.substringBefore('-')
    val parts = numericPart.split('.').mapNotNull { it.toIntOrNull() }
    if (filexVersion == libs.versions.filexVersionDefault.get() || parts.size != 3) {
        1
    } else {
        parts[0] * 10_000 + parts[1] * 100 + parts[2]
    }
}

val releaseStoreFile = providers.environmentVariable("FILEX_KEYSTORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("FILEX_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("FILEX_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("FILEX_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

android {
    namespace = "io.github.mgarmash.filex"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        applicationId = "io.github.mgarmash.filex"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = filexVersionCode
        versionName = filexVersion
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = true
        error += "MissingTranslation"
    }
}

kotlin {
    jvmToolchain(17)
}

// The UnifiedPush connector embeds the fixed Web Push classes and also brings
// the JVM Tink artifact transitively; use the Android artifact as upstream recommends.
configurations.configureEach {
    val tinkAndroid = "com.google.crypto.tink:tink-android:${libs.versions.tinkAndroid.get()}"
    resolutionStrategy {
        force(tinkAndroid)
        dependencySubstitution {
            substitute(module("com.google.crypto.tink:tink")).using(module(tinkAndroid))
        }
    }
}

licensee {
    allow("Apache-2.0")
    allow("MIT")
    allow("BSD-2-Clause")
    allow("BSD-3-Clause")
    bundleAndroidAsset.set(true)
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:api"))
    implementation(project(":core:sync"))
    implementation(project(":core:model"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.navigation.compose)
    implementation(libs.androidx.browser)
    implementation(libs.unifiedpush.connector)
    implementation(libs.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.coil.svg)
    implementation(libs.markdown.renderer.android)
    implementation(libs.markdown.renderer.m3.android)
    implementation(libs.room.runtime)

    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.work.testing)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.work.testing)
}
