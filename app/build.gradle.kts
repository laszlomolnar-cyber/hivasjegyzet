plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Minden GitHub-os fordítás eggyel nagyobb verziószámot kap, így a frissítés
// a régi verzió fölé települ (a jegyzetek megmaradnak).
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "hu.lacko.hivasjegyzet"
    compileSdk = 34

    defaultConfig {
        applicationId = "hu.lacko.hivasjegyzet"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // Az aláíró kulcs NINCS a kódban: a GitHub Secrets-ből érkezik
    // (SIGNING_KEYSTORE_B64, SIGNING_PASSWORD). Az állandó kulcs miatt
    // az új verzió a régi fölé települ, a jegyzetek megmaradnak.
    val ksFile = file(System.getenv("SIGNING_KEYSTORE_PATH") ?: "hivasjegyzet.jks")
    val ksPass = System.getenv("SIGNING_PASSWORD") ?: ""
    val hasKey = ksFile.exists() && ksPass.isNotEmpty()

    signingConfigs {
        if (hasKey) {
            create("sajat") {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = "hivasjegyzet"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasKey) signingConfigs.getByName("sajat")
                            else signingConfigs.getByName("debug")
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
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
