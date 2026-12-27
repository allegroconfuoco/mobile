plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

android {
    namespace = "com.callmetrinity.fuoco"
    compileSdk = 37

    defaultConfig {
        // Même identifiant que l'app React Native : c'est ce qui permet la mise à jour sur place.
        applicationId = "com.callmetrinity.fuoco"
        minSdk = 26
        targetSdk = 36
        // Fournis par la CI (le versionCode doit rester supérieur à celui des releases 3.x).
        versionCode = providers.environmentVariable("FUOCO_VERSION_CODE").getOrElse("1").toInt()
        versionName = providers.environmentVariable("FUOCO_VERSION_NAME").getOrElse("4.0.0-dev")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Même variable que l'app React Native. À défaut, la machine qui héberge l'émulateur.
        val apiUrl = providers.environmentVariable("EXPO_PUBLIC_API_URL")
            .orElse(providers.gradleProperty("fuoco.apiUrl"))
            .getOrElse("http://10.0.2.2:8000")
        buildConfigField("String", "API_URL", "\"${apiUrl.trimEnd('/')}\"")
    }

    // Même clé que l'app React Native, sans quoi Android refuse la mise à jour. Sans keystore,
    // l'APK de release sort non signé.
    val keystore = providers.environmentVariable("FUOCO_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // Le moteur de YAMNet pèse 4 Mo par type de processeur. Ceux d'avant 2017 environ sont exclus.
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // Compressé dans l'APK, que l'app télécharge elle-même à chaque mise à jour.
    packaging { jniLibs.useLegacyPackaging = true }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

sqldelight {
    databases {
        create("FuocoDatabase") {
            packageName = "com.callmetrinity.fuoco.db"
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core.splashscreen)
    implementation(libs.coroutines.android)
    implementation(libs.sqldelight.android)
    implementation(libs.sqldelight.coroutines)
    implementation(libs.serialization.json)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.litert)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.sqldelight.jvm)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    // Compose en apporte une version plus ancienne, qui plante depuis Android 16.
    androidTestImplementation(libs.androidx.espresso)
}
