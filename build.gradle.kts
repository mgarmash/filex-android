plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.licensee) apply false
}

tasks.register("integrationTest") {
    description = "Runs all integration tests against a disposable filex server."
    group = "verification"
    dependsOn(":core:api:integrationTest", ":core:data:integrationTest")
}
