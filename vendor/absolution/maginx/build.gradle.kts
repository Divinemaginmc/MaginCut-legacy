// MAGIN X — standalone AI chat side-app (separate APK, own appId). Absolution CI builds only :app.
plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.absolute.maginx"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.absolute.maginx"
    minSdk = 24
    targetSdk = 36
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    // The build number rides in versionName and About, so the user can always verify which build is really installed.
    versionName = "1.5-" + (System.getenv("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 0)
    buildConfigField("String", "MX_LABEL", "\"MAGIN X v-1.5-" + (System.getenv("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 0) + "\"")
  }

  signingConfigs {
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    create("optimized") {
      initWith(getByName("debug"))
      isDebuggable = false
      isJniDebuggable = false
      matchingFallbacks += listOf("release", "debug")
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
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
  // The live tool-calling test (LiveAgentTest) runs ChatEngine in plain JVM: android.util.Log becomes a no-op.
  testOptions {
    unitTests.isReturnDefaultValues = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  // SUPABASE_URL / SUPABASE_ANON_KEY (publishable) ARE baked: accounts, chat sync, owner console - all through
  // validated RPCs. MX_GOOGLE_WEB_CLIENT_ID is added to .env by CI from google-services.json.
  // Free-tier chat keys only. Paid/premium keys stay owner-side (gateway), never in this APK.
  listOf(
    "JSON2VIDEO_API_KEY", "KIE_API_KEY", "WAVESPEED_API_KEY", "FAL_KEY", "VOICEACT_API_KEY",
    "KLIPY_API_KEY", "GIPHY_API_KEY", "NVIDIA_API_KEY",
    // Engines removed after the 5 Dec 2026 engine test: their keys are no longer used, so they stay out of the APK.
    "GEMINI_API_KEY", "RUNCRATE_API_KEY", "PLUGSKY_API_KEY", "HF_TOKEN", "CLOUDFLARE_API_TOKEN", "CLOUDFLARE_ACCOUNT_ID"
  ).forEach { ignoreList.add(it) }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.okhttp)
  implementation(libs.coil.compose)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  testImplementation(libs.junit)
  // Real org.json + a Main dispatcher for the live end-to-end tool-calling test (CI only, MX_LIVE=1).
  testImplementation("org.json:json:20250517")
  testImplementation(libs.kotlinx.coroutines.test)
}

// The live tool-calling test only runs when CI sets MX_LIVE=1 (passed explicitly to the test JVM).
tasks.withType<Test>().configureEach {
  System.getenv("MX_LIVE")?.let { environment("MX_LIVE", it) }
}
