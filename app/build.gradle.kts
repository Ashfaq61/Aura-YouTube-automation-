plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
}

if (file("google-services.json").exists()) {
  apply(plugin = "com.google.gms.google-services")
}

val auraKeystorePath = providers.environmentVariable("AURA_KEYSTORE_PATH").orNull?.trim().orEmpty()
val auraKeystorePassword = providers.environmentVariable("AURA_KEYSTORE_PASSWORD").orNull.orEmpty()
val auraKeyAlias = providers.environmentVariable("AURA_KEY_ALIAS").orNull?.trim().orEmpty()
val auraKeyPassword = providers.environmentVariable("AURA_KEY_PASSWORD").orNull.orEmpty()
val hasAnyAuraSigningVar =
  auraKeystorePath.isNotEmpty() ||
    auraKeystorePassword.isNotEmpty() ||
    auraKeyAlias.isNotEmpty() ||
    auraKeyPassword.isNotEmpty()
val isGithubActions =
  providers.environmentVariable("GITHUB_ACTIONS").orNull.equals("true", ignoreCase = true)
val requestedTasksLower = gradle.startParameter.taskNames.map { it.lowercase() }
val isDebugApkPackagingRequested =
  requestedTasksLower.any { task ->
    (task.contains("assemble") || task.contains("package") || task.contains("bundle") || task.contains("install") || task.contains("validatesigning")) &&
      !task.contains("release") &&
      !task.contains("unittest")
  }

if (hasAnyAuraSigningVar || (isGithubActions && isDebugApkPackagingRequested)) {
  if (
    auraKeystorePath.isEmpty() ||
      auraKeystorePassword.isEmpty() ||
      auraKeyAlias.isEmpty() ||
      auraKeyPassword.isEmpty()
  ) {
    throw org.gradle.api.GradleException(
      "Missing required Debug APK signing environment variables. " +
        "All of AURA_KEYSTORE_PATH, AURA_KEYSTORE_PASSWORD, AURA_KEY_ALIAS, and AURA_KEY_PASSWORD must be set."
    )
  }
  val auraKeystoreFile = file(auraKeystorePath)
  if (!auraKeystoreFile.isFile || auraKeystoreFile.length() == 0L) {
    throw org.gradle.api.GradleException(
      "AURA_KEYSTORE_PATH does not point to a valid non-empty keystore file: $auraKeystorePath"
    )
  }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.auraai.ytkmpq"
    minSdk = 24
    targetSdk = 36
    versionCode = 4
    versionName = "4.0.2"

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
    create("auraCiDebug") {
      if (auraKeystorePath.isNotEmpty()) {
        storeFile = file(auraKeystorePath)
        storePassword = auraKeystorePassword
        keyAlias = auraKeyAlias
        keyPassword = auraKeyPassword
      }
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
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig =
        if (auraKeystorePath.isNotEmpty()) {
          signingConfigs.getByName("auraCiDebug")
        } else {
          signingConfigs.getByName("debugConfig")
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

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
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
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.play.services.auth)
  implementation(libs.retrofit)
  implementation(libs.androidx.work.runtime.ktx)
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
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

