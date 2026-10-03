plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.servojoy.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.servojoy.app"
        minSdk = 26          // Android 8.0 ou mais novo
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // Chave fixa: permite instalar versões novas por cima, sem desinstalar
    signingConfigs {
        create("fixa") {
            storeFile = file("servojoy.keystore")
            storePassword = "servojoy"
            keyAlias = "servojoy"
            keyPassword = "servojoy"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("fixa")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixa")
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
        checkReleaseBuilds = false
        abortOnError = false
    }
}
