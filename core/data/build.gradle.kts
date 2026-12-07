plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.mgarmash.filex.data"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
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

dependencies {
    implementation(project(":core:api"))
    implementation(project(":core:sync"))
    implementation(project(":core:model"))
}
