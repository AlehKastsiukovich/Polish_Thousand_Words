plugins {
    id("multiplatformComposeLibrary")
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.polish.thousand.core.designsystem"
    }
}
