import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.ByteArrayOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val semverTagRegex = Regex("^[vV]?\\d+\\.\\d+(?:\\.\\d+)?(?:[-+].*)?$")

fun normalizeVersionTag(raw: String?): String? {
  val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  if (!semverTagRegex.matches(trimmed)) return null
  return trimmed.trimStart('v', 'V').trim().takeIf { it.isNotEmpty() }
}

fun computeVersionCode(versionName: String): Int {
  val core = versionName.substringBefore('-').substringBefore('+').trim()
  val parts = core.split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
  val major = parts.getOrElse(0) { 1 }.coerceIn(0, 200_000)
  val minor = parts.getOrElse(1) { 0 }.coerceIn(0, 99)
  val patch = parts.getOrElse(2) { 0 }.coerceIn(0, 99)
  return major * 10_000 + minor * 100 + patch
}

fun readGitTag(vararg args: String): String? {
  if (!rootDir.resolve(".git").exists()) return null
  return runCatching {
    val exec = providers.exec {
      workingDir = rootDir
      commandLine("git", *args)
      isIgnoreExitValue = true
      errorOutput = ByteArrayOutputStream()
    }
    if (exec.result.get().exitValue == 0) {
      normalizeVersionTag(exec.standardOutput.asText.get())
    } else {
      null
    }
  }.getOrNull()
}

fun resolveVersionName(): String {
  val fallbackVersion = "1.9.3"

  // 1. Explicit Gradle property passed from CI or CLI (e.g. -PversionTag=v1.9.3)
  val propTag = normalizeVersionTag(providers.gradleProperty("versionTag").orNull)
  if (propTag != null) return propTag

  // 2. GitHub Actions tag ref when running on a pushed tag
  val ghRef = providers.environmentVariable("GITHUB_REF").orNull?.trim().orEmpty()
  val ghRefType = providers.environmentVariable("GITHUB_REF_TYPE").orNull?.trim().orEmpty()
  val ghRefName = providers.environmentVariable("GITHUB_REF_NAME").orNull?.trim().orEmpty()
  if (ghRef.startsWith("refs/tags/") || ghRefType == "tag") {
    val envTag = normalizeVersionTag(
      ghRefName.ifEmpty { ghRef.removePrefix("refs/tags/") }
    )
    if (envTag != null) return envTag
  }

  // 3. Git repository tags (exact tag on HEAD first, then nearest reachable version tag)
  readGitTag("describe", "--tags", "--exact-match", "--match", "v[0-9]*", "HEAD")?.let { return it }
  readGitTag("describe", "--tags", "--exact-match", "--match", "[0-9]*", "HEAD")?.let { return it }
  readGitTag("describe", "--tags", "--match", "v[0-9]*", "--abbrev=0")?.let { return it }
  readGitTag("describe", "--tags", "--match", "[0-9]*", "--abbrev=0")?.let { return it }

  // 4. Safe fallback when no .git or tags exist (e.g. AI Studio container)
  return fallbackVersion
}

val resolvedVersionName = resolveVersionName()
val resolvedVersionCode = computeVersionCode(resolvedVersionName)

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }
  ndkVersion = "27.3.13750724"

  defaultConfig {
    applicationId = "com.aistudio.panelflow.krmvqz"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName

    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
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
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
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
  androidResources {
    noCompress += listOf("tflite", "onnx")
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

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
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
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.junrar)
  implementation(libs.litert)
  implementation(libs.onnxruntime.android)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.mlkit.text.recognition.japanese)
  implementation(libs.mlkit.text.recognition.korean)
  implementation(libs.mlkit.text.recognition.chinese)
  implementation(libs.mlkit.language.id)
  implementation(libs.mlkit.translate)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.play.services.nearby)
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
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
