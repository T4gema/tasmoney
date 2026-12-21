plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    android {
        namespace = "app.budgetmensile.ui"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()
    }
    // Serve a provare le schermate sul PC, senza telefono né emulatore.
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.all { linkerOpts("-lsqlite3") }
        it.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.icons)
        }
        iosMain.dependencies { implementation(libs.compose.backhandler) }
        iosTest.dependencies { implementation(kotlin("test")) }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.uitest)
            implementation(compose.desktop.currentOs)
            // Il "thread principale", che sul telefono c'è già.
            implementation(libs.coroutines.swing)
            implementation(libs.sqldelight.jvm)
        }
    }
}

// Il motivo di un test fallito si legge subito anche su GitHub.
tasks.withType<AbstractTestTask>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
