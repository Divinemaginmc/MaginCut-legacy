import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Properties
import java.util.TimeZone

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  alias(libs.plugins.firebase.crashlytics)
}

// Absolution v-MAJOR:MINOR · DATE, read from /version.properties (shared with CI).
val absVersion = Properties().apply {
  rootProject.file("version.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val absMajor = absVersion.getProperty("major", "2").trim().toInt()
val absMinor = absVersion.getProperty("minor", "0").trim().toInt()
// CI passes BUILD_DATE=yyyy-MM-dd; local builds stamp today (UTC).
val absDate = System.getenv("BUILD_DATE")?.takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) }
  ?: SimpleDateFormat("yyyy-MM-dd").apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.absolute.magin"
    minSdk = 24
    targetSdk = 36
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    versionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "$absMajor.$absMinor"
    buildConfigField("int", "ABS_MAJOR", "$absMajor")
    buildConfigField("int", "ABS_MINOR", "$absMinor")
    buildConfigField("String", "ABS_BUILD_DATE", "\"$absDate\"")
    buildConfigField("int", "ABS_BUILD_NUMBER", "${System.getenv("VERSION_CODE")?.toIntOrNull() ?: 0}")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
      buildConfigField("boolean", "APPCHECK_DEBUG_FALLBACK", "false")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
      buildConfigField("boolean", "APPCHECK_DEBUG_FALLBACK", "true")
    }
    // CI build shipped as the GitHub release APK. Same package and debug signing as `debug`, so it
    // installs over earlier builds, but it is NOT debuggable. A debuggable Compose app runs with
    // most ART optimisations off and does not install the Compose baseline profiles, which made tab
    // switches, scrolling and animations noticeably laggy.
    create("optimized") {
      initWith(getByName("debug"))
      isDebuggable = false
      isJniDebuggable = false
      matchingFallbacks += listOf("release", "debug")
      buildConfigField("boolean", "APPCHECK_DEBUG_FALLBACK", "true")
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
        it.systemProperty("robolectric.dependency.repo.id", "google-maven-central-mirror")
      }
    }
  }
  lint {
    // Don't let lintVital block the non-debuggable `optimized` CI build.
    checkReleaseBuilds = false
    abortOnError = false
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation("androidx.core:core-ktx:1.13.1")
  // v-2:2 Media engine: strip GPS from shared photos (lossless metadata rewrite).
  implementation("androidx.exifinterface:exifinterface:1.3.7")
  implementation("androidx.appcompat:appcompat:1.7.0")
  implementation("androidx.activity:activity-ktx:1.9.1")
  implementation("androidx.documentfile:documentfile:1.0.1")
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.coil.gif)
  implementation(libs.coil.video)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.analytics) // DAU, countries, devices, versions (owner monitoring)
  implementation(libs.firebase.crashlytics) // crash reports
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // Native YouTube scope (AuthorizationClient) right after the Google sign-in.
  implementation("com.google.android.gms:play-services-auth:21.3.0")
  implementation(libs.androidx.webkit)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp) // MQTT-over-WSS transport for Messages
  // MAGIN-X offline core #1: Gemini Nano on-device via ML Kit GenAI Prompt API (Android 8+, AICore devices)
  implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
  // MAGIN-X offline core #2: MediaPipe LLM Inference running ungated Qwen2.5 .task models on-device
  implementation("com.google.mediapipe:tasks-genai:0.10.35")
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
