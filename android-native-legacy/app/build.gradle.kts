plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
}

// Local-only settings. `.env` is gitignored; `.env.example` documents the keys.
val localEnv: Map<String, String> =
  listOf(".env.example", ".env")
    .map { rootProject.file(it) }
    .filter { it.exists() }
    .flatMap { file ->
      file.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .map { it.substringBefore("=").trim() to it.substringAfter("=").trim().trim('"') }
    }
    .toMap() // later files (.env) override earlier ones (.env.example)

// Demo data (seeded jobs + the fake 3 s telemetry loop). On for debug builds, off for release.
// Override either way with -PdemoMode=true|false.
val demoModeOverride: String? = providers.gradleProperty("demoMode").orNull

android {
  namespace = "com.restorationai.android"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.restorationai.android"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Sync backend base URL, e.g. https://your-server.example.com/api/ (trailing slash added if missing).
    // Set with -PapiBaseUrl=... or API_BASE_URL in .env. Empty means sync is off and every job stays
    // on this device only (the app works fully offline either way).
    val apiBaseUrl = (providers.gradleProperty("apiBaseUrl").orNull ?: localEnv["API_BASE_URL"]).orEmpty()
    buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    manifestPlaceholders["usesCleartextTraffic"] = "false"
  }

  // Release signing only when a keystore is supplied through the environment (e.g. CI).
  // Debug builds use the standard Android debug key from ~/.android/debug.keystore.
  val releaseKeystorePath: String? = System.getenv("KEYSTORE_PATH")
  signingConfigs {
    if (releaseKeystorePath != null) {
      create("release") {
        storeFile = file(releaseKeystorePath)
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (releaseKeystorePath != null) {
        signingConfig = signingConfigs.getByName("release")
      }
      // Never ship the Gemini key inside a release APK. Release builds use the offline
      // report generator until Gemini calls go through a backend (or Firebase AI Logic).
      buildConfigField("String", "GEMINI_API_KEY", "\"\"")
      buildConfigField("boolean", "DEMO_MODE", (demoModeOverride ?: "false").toBoolean().toString())
    }
    debug {
      // Developer key from your local .env, for debug builds on your own device only.
      val devKey = localEnv["GEMINI_API_KEY"].orEmpty()
      buildConfigField("String", "GEMINI_API_KEY", "\"$devKey\"")
      buildConfigField("boolean", "DEMO_MODE", (demoModeOverride ?: "true").toBoolean().toString())
      // Lets a debug build talk to a backend on your LAN over plain http (e.g. http://192.168.1.20:3000/api/).
      manifestPlaceholders["usesCleartextTraffic"] = "true"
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

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.mlkit.text.recognition)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.okhttp.mockwebserver)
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
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
