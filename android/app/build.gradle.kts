plugins {
    id("com.android.application")
}

val ciVersionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 1
val releaseKeyPath = providers.environmentVariable("RADAR_KEYSTORE_PATH").orNull

android {
    namespace = "com.bryle.workflowradar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bryle.workflowradar"
        minSdk = 26
        targetSdk = 34
        versionCode = ciVersionCode
        versionName = "1.0.$ciVersionCode"
    }

    signingConfigs {
        if (releaseKeyPath != null) {
            create("ciRelease") {
                storeFile = file(releaseKeyPath)
                storePassword = providers.environmentVariable("RADAR_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("RADAR_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("RADAR_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseKeyPath != null) signingConfig = signingConfigs.getByName("ciRelease")
        }
    }
}

