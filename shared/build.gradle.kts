plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    android {
        namespace = "app.budgetmensile.shared"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()
    }
    // Serve a lanciare i test sul PC, senza telefono né emulatore.
    jvm()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.datetime)
            implementation(libs.serialization.json)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        // Codice che usa le librerie Java, uguale su Android e nei test sul PC.
        androidMain { kotlin.srcDir("src/jvmCommon/kotlin") }
        jvmMain { kotlin.srcDir("src/jvmCommon/kotlin") }
        androidMain.dependencies { implementation(libs.sqldelight.android) }
        iosMain.dependencies { implementation(libs.sqldelight.native) }
        jvmTest.dependencies { implementation(libs.sqldelight.jvm) }
    }
}

sqldelight {
    databases {
        create("BudgetDatabase") { packageName.set("app.budgetmensile.db") }
    }
}
