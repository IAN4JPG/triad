import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}


// Signing stabil untuk update menimpa tanpa uninstall dan tanpa login ulang.
// Keystore TIDAK ada di repo. Lokasi dan password dibaca dari file lokal
// mode 600 di luar repo, atau dari environment variable. Bila file itu
// tidak ada, Gradle memakai debug keystore bawaan yang bisa berbeda antar
// mesin, dan APK hasilnya mungkin tidak bisa menimpa versi terpasang.
val mikuSigningPropsFile = file(
    System.getenv("TRIAD_SIGNING_PROPERTIES")
        ?: "${System.getProperty("user.home")}/.local/share/miku-duo/signing/signing.properties"
)
val mikuSigningProps = Properties().apply {
    if (mikuSigningPropsFile.isFile) {
        mikuSigningPropsFile.inputStream().use { load(it) }
    }
}
fun signingValue(key: String, envKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: mikuSigningProps.getProperty(key)?.takeIf { it.isNotBlank() }

android {
    namespace = "id.mikuduo.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "id.mikuduo.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "0.8.7"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("stableDebug") {
            val storePath = signingValue("storeFile", "MIKU_DUO_KEYSTORE")
            if (storePath != null && file(storePath).isFile) {
                storeFile = file(storePath)
                storePassword = signingValue("storePassword", "MIKU_DUO_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "MIKU_DUO_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "MIKU_DUO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            // Hanya pakai signing stabil bila keystore persisten benar ada.
            // Package tetap id.mikuduo.app dan versionCode naik tiap rilis,
            // jadi Android memasang APK baru menimpa versi lama dan data
            // aplikasi beserta sesi WebView tetap utuh.
            val stable = signingConfigs.getByName("stableDebug")
            if (stable.storeFile != null) {
                signingConfig = stable
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        checkTestSources = false
    }
    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES"
        )
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.webkit:webkit:1.12.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
