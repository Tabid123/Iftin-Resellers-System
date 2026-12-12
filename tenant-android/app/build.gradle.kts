plugins {
    id("com.android.application") version "8.1.4"
    id("org.jetbrains.kotlin.android") version "1.9.20"
}

android {
    namespace = "com.iftin.tenant"
    compileSdk = 34

    defaultConfig {
        applicationId = System.getenv("PILOT_APP_ID") ?: "com.iftin.tenant.ayaan.pilot"
        manifestPlaceholders["pilotAppName"] = System.getenv("PILOT_APP_NAME") ?: "Ayaan Data Pilot"
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(9) ?: 9
        minSdk = 23
        targetSdk = 34
        versionName = if (applicationId == "com.iftin.tenant.kaafiye_market.preview4") "0.9.4" else "0.9"
    }

    sourceSets["main"].assets.srcDir(project.layout.buildDirectory.dir("storefront-assets"))
    sourceSets["main"].res.srcDir(project.layout.buildDirectory.dir("storefront-res"))
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.4" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation(platform("androidx.compose:compose-bom:2023.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
