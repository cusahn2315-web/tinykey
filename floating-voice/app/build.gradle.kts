plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional: sign the debug APK with an existing debug keystore (VOICE_DEBUG_KEYSTORE=/path/to/debug.keystore).
// Without it Gradle uses the usual ~/.android/debug.keystore.
val localDebugKeystore = System.getenv("VOICE_DEBUG_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

android {
    // Classes stay in com.saturnstudio.tinykey (the JNI names in tinykey.c and the shared Engine/Mic/Talk code
    // are unchanged); only the app id differs so it installs next to tinykey 천지인.
    namespace = "com.saturnstudio.tinykey"
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "com.saturnstudio.tinykey.voice"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" }          // tinyasr is built for 64-bit ARM only
        externalNativeBuild { cmake { arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON" } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }

    signingConfigs {
        if (localDebugKeystore != null) create("localDebug") {
            storeFile = localDebugKeystore
            storePassword = System.getenv("VOICE_DEBUG_STORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("VOICE_DEBUG_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("VOICE_DEBUG_KEY_PASSWORD") ?: "android"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.findByName("localDebug") }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    // The models are mapped straight from the APK, so they must lie there as they are.
    androidResources { noCompress += listOf("tzf", "onnx", "bin") }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("bundled"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Reuse the same tinyasr models as the phone keyboard (../Models in the repository root).
val bundleModels by tasks.registering(Sync::class) {
    val repo = rootProject.layout.projectDirectory.dir("..")
    into(layout.buildDirectory.dir("bundled"))
    from(repo.dir("Models")) { include("*.tzf", "*.onnx", "*.bin"); into("models") }
    from(repo.file("LICENSE"))
    from(repo.file("NOTICES.txt"))
    doFirst {
        check(repo.file("Models/ko.tzf").asFile.exists()) { "No models yet: run scripts/build_tinyasr_android.sh first" }
    }
}
tasks.named("preBuild") { dependsOn(bundleModels) }

dependencies {
    testImplementation("junit:junit:4.13.2")
}
