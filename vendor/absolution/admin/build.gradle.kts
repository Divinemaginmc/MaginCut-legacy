// ABSOLUTION Admin: a small connector app for the owner console (absolution-app.vercel.app/admin.html).
// Plain framework WebView, no Compose. CI builds it after MAGIN X and publishes Admin-build-N.apk.
plugins {
  alias(libs.plugins.android.application)
}

android {
  namespace = "com.absolute.admin"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.absolute.admin"
    minSdk = 24
    targetSdk = 36
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    versionName = "1.0"
    buildConfigField("String", "ADMIN_URL", "\"https://absolution-app.vercel.app/admin.html\"")
    buildConfigField("String", "ADMIN_LABEL", "\"ABSOLUTION Admin v-1:0\"")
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
    buildConfig = true
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
}

dependencies {
  implementation(libs.androidx.swiperefreshlayout)
}
