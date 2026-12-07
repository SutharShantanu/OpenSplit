plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.aboutlibraries)
  alias(libs.plugins.androidx.baselineprofile)
  id("com.google.gms.google-services")
}

android {
  namespace = "com.opensplit"
  // 37 is required by material3 1.5.0-alpha (M3 Expressive) and the compose-ui it pulls in.
  // Compiling against 37 does not change runtime behaviour — targetSdk below still governs that.
  compileSdk = 37

  defaultConfig {
    applicationId = "open.split_07"
    minSdk = 24
    targetSdk = 36
    // CI sets both from the run number (see .github/workflows); local builds stay 1 / baseVersion,
    // which also tells AppUpdater to skip the automatic update check.
    val baseVersion = "1.0"
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
    versionName = System.getenv("VERSION_NAME")?.ifBlank { null } ?: baseVersion

    // Host Firebase Auth action links (password reset, etc.) are sent on — see the
    // App Link intent-filter in AndroidManifest.xml.
    val firebaseAuthActionHost = "opensplit-fe83f.firebaseapp.com"
    manifestPlaceholders["firebaseAuthActionHost"] = firebaseAuthActionHost
    buildConfigField("String", "FIREBASE_AUTH_ACTION_HOST", "\"$firebaseAuthActionHost\"")

    val envGeminiKey = rootProject.file(".env").takeIf { it.exists() }
      ?.readLines()
      ?.firstOrNull { it.trim().startsWith("GEMINI_API_KEY=") }
      ?.substringAfter("=")
      ?.trim()
      ?.trim('"', '\'')
    val geminiApiKey = System.getenv("GEMINI_API_KEY")?.ifEmpty { null }
      ?: envGeminiKey
      ?: ""
    buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")

    val isPaymentDetectionChannel =
      (System.getenv("VERSION_NAME")?.endsWith("-pd") == true) ||
        project.hasProperty("paymentDetectionBuild")
    buildConfigField("boolean", "PAYMENT_DETECTION_CHANNEL", "$isPaymentDetectionChannel")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    val debugStore = file("${rootDir}/debug.keystore")
    create("debugConfig") {
      storeFile = debugStore
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
    create("release") {
      val customPath = System.getenv("KEYSTORE_PATH")
      val releaseStore = if (!customPath.isNullOrEmpty()) file(customPath) else file("${rootDir}/my-upload-key.jks")
      val storePass = System.getenv("STORE_PASSWORD")
      if (releaseStore.exists() && !storePass.isNullOrEmpty()) {
        storeFile = releaseStore
        storePassword = storePass
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD") ?: storePass
      } else {
        // Fallback to debug signing when release keystore is not provided
        storeFile = debugStore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Generate with a device attached: ./gradlew :app:generateBaselineProfile
// The result is checked in under src/release/generated/baselineProfiles and shipped via profileinstaller.
baselineProfile {
  automaticGenerationDuringBuild = false
  dexLayoutOptimization = true
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  // GEMINI_API_KEY is handled manually above with safe fallback quoting to avoid invalid syntax in BuildConfig
  ignoreList.add("GEMINI_API_KEY")
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material3)
  implementation(libs.mlkit.barcode.scanning)
  implementation("com.tom-roush:pdfbox-android:2.0.27.0")
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.security.crypto)
  implementation(libs.zxing.core)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.storage)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.functions)
  implementation(libs.googleid)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.glance.material3)
  implementation(libs.haze)
  implementation(libs.aboutlibraries.compose.m3)
  implementation(libs.androidx.profileinstaller)
  "baselineProfile"(project(":baselineprofile"))

  implementation(libs.coil.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
