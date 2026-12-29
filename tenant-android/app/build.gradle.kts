plugins {
    id("com.android.application") version "8.10.1"
    id("org.jetbrains.kotlin.android") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("com.google.gms.google-services") version "4.4.4" apply false
}

if (file("google-services.json").isFile) apply(plugin = "com.google.gms.google-services")

val production = System.getenv("NATIVE_PRODUCTION_SIGNING") == "true"
fun releaseEnv(key: String): String = System.getenv(key)?.takeIf { it.isNotBlank() }
    ?: error("Missing production signing configuration: $key")

android {
    namespace = "com.iftin.tenant"
    compileSdk = 36

    defaultConfig {
        applicationId = if (production) releaseEnv("NATIVE_APP_ID") else System.getenv("PILOT_APP_ID") ?: "com.iftin.tenant.ayaan.pilot"
        manifestPlaceholders["pilotAppName"] = System.getenv("PILOT_APP_NAME") ?: "Ayaan Data Pilot"
        versionCode = if (production) releaseEnv("NATIVE_VERSION_CODE").toInt() else (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(9) ?: 9)
        // Firebase Messaging 26 requires API 24 in every build variant.
        minSdk = 24
        targetSdk = 36
        versionName = if (production) releaseEnv("NATIVE_VERSION_NAME") else "0.9.17"
    }

    sourceSets["main"].assets.srcDir(project.layout.buildDirectory.dir("storefront-assets"))
    sourceSets["main"].res.srcDir(project.layout.buildDirectory.dir("storefront-res"))
    signingConfigs {
        if (production) create("production") {
            storeFile = file(releaseEnv("ANDROID_KEYSTORE_PATH"))
            storePassword = releaseEnv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = releaseEnv("ANDROID_KEY_ALIAS")
            keyPassword = releaseEnv("ANDROID_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (production) "production" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    androidResources { noCompress += "wav" }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("androidx.activity:activity-compose:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation(platform("androidx.compose:compose-bom:2023.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
