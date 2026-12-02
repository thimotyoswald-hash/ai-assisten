plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun readConfigSecret(key: String): String {
    val envValue = System.getenv(key)?.trim().orEmpty()
    if (envValue.isNotEmpty()) return envValue

    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        val props = java.util.Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val propValue = props.getProperty(key)?.trim().orEmpty()
        if (propValue.isNotEmpty()) return propValue
    }
    return ""
}

fun escapeForBuildConfig(value: String): String {
    return value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
}

android {
    namespace = "com.temanai.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.temanai.assistant"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        // Token Google AI Studio disuntikkan saat cloud build via GitHub Secrets (GEMINI_API_KEY)
        // atau local.properties, sehingga tidak pernah di-hardcode di kode sumber.
        val geminiApiKey = escapeForBuildConfig(readConfigSecret("GEMINI_API_KEY"))
        val geminiModel = escapeForBuildConfig(
            readConfigSecret("GEMINI_MODEL").ifEmpty { "gemini-2.5-pro" }
        )

        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
        buildConfigField("String", "GEMINI_MODEL", "\"$geminiModel\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
