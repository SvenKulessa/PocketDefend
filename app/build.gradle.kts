import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Share the existing AI Studio release file resolution with the preflight only.
val releaseKeystoreFile = file(System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks")

val offlineQaEnabled = providers.gradleProperty("pocketdefend.offlineQa")
  .map { it.toBooleanStrict() }
  .orElse(false)

val offlineQa2Enabled = providers.gradleProperty("pocketdefend.offlineQa2")
  .map { it.toBooleanStrict() }
  .orElse(false)

check(!offlineQa2Enabled.get() || offlineQaEnabled.get()) {
  "Offline-QA2 requires pocketdefend.offlineQa=true."
}

val offlineQa3Enabled = providers.gradleProperty("pocketdefend.offlineQa3")
  .map { it.toBooleanStrict() }
  .orElse(false)

check(!offlineQa3Enabled.get() || offlineQaEnabled.get()) {
  "Offline-QA3 requires pocketdefend.offlineQa=true."
}
check(!(offlineQa2Enabled.get() && offlineQa3Enabled.get())) {
  "Offline-QA2 and Offline-QA3 are mutually exclusive."
}

val offlineQa4Enabled = providers.gradleProperty("pocketdefend.offlineQa4")
  .map { it.toBooleanStrict() }
  .orElse(false)

check(!offlineQa4Enabled.get() || offlineQaEnabled.get()) {
  "Offline-QA4 requires pocketdefend.offlineQa=true."
}
check(!(offlineQa4Enabled.get() && (offlineQa2Enabled.get() || offlineQa3Enabled.get()))) {
  "Offline-QA4 cannot be combined with Offline-QA2 or Offline-QA3."
}

if (offlineQaEnabled.get()) {
  // A QA artifact is intentionally not allowed to include private local provider config.
  check(!rootProject.file(".env").exists() && !file(".env").exists() &&
    !file("google-services.json").exists() &&
    fileTree("src") { include("**/google-services.json", "**/.env") }.isEmpty) {
    "Offline-QA requires a clean checkout without private provider configuration."
  }
}

val playIntegrityEnabled = providers.gradleProperty("devicecare.playIntegrity")
  .map { it.toBooleanStrict() }
  .orElse(false)

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 2 } }

  defaultConfig {
    applicationId = "com.aistudio.formwerk.vktmrx"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("boolean", "USE_PLAY_INTEGRITY", "false")
    buildConfigField("boolean", "OFFLINE_QA", "false")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      storeFile = releaseKeystoreFile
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
      buildConfigField("boolean", "USE_PLAY_INTEGRITY", playIntegrityEnabled.get().toString())
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    // Explicit, isolated internal test variant. Normal debug/release remain unchanged.
    if (offlineQaEnabled.get()) {
      create("qa") {
        initWith(getByName("debug"))
        // QA2, QA3 and QA4 are independent opt-ins using the same offline source-set.
        val qaVariant = when {
          offlineQa4Enabled.get() -> "qa4"
          offlineQa3Enabled.get() -> "qa3"
          offlineQa2Enabled.get() -> "qa2"
          else -> "qa"
        }
        applicationIdSuffix = "." + qaVariant
        versionNameSuffix = "-" + qaVariant
        manifestPlaceholders["pocketdefendQaLabel"] =
          when (qaVariant) {
            "qa4" -> "PocketDefend QA4"
            "qa3" -> "PocketDefend QA3"
            "qa2" -> "PocketDefend QA2"
            else -> "PocketDefend QA"
          }
        matchingFallbacks += listOf("debug")
        buildConfigField("boolean", "OFFLINE_QA", "true")
        buildConfigField("boolean", "USE_PLAY_INTEGRITY", "false")
        signingConfig = signingConfigs.getByName("debugConfig")
      }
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
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// No release credentials are required for ordinary debug, offline QA or IDE sync.
// AGP still validates the actual store, alias and APK/AAB signature.
val verifyReleaseSigningCredentials = tasks.register("verifyReleaseSigningCredentials") {
  group = "verification"
  description = "Reject missing release signing credentials without logging values or paths."
  doLast {
    val missing = listOf("STORE_PASSWORD", "KEY_PASSWORD").filter {
      System.getenv(it).isNullOrBlank()
    }
    check(missing.isEmpty()) {
      "RELEASE_SIGNING_CREDENTIALS_MISSING: " + missing.joinToString(", ")
    }
    check(releaseKeystoreFile.isFile && releaseKeystoreFile.canRead() &&
      releaseKeystoreFile.length() > 0) {
      "RELEASE_SIGNING_KEYSTORE_UNAVAILABLE"
    }
  }
}

val guardedReleaseTasks = setOf(
  "validateSigningRelease", "packageRelease", "packageReleaseBundle",
  "signReleaseBundle", "bundleRelease", "assembleRelease",
)
tasks.configureEach {
  if (this.name in guardedReleaseTasks) dependsOn(verifyReleaseSigningCredentials)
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
  // Do not add Guava directly to the app. Only constrain the existing transitive runtime use.
  // CI verifies the final resolved graph and blocks on CVE-2026-102554.
  constraints {
    implementation("com.google.guava:guava:33.8.0-android") {
      because("CVE-2026-102554: exclude vulnerable transitive Guava from Android runtime")
    }
  }
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.playintegrity)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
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
