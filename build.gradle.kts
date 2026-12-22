plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.datanet.portal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.datanet.portal"
        minSdk = 24
        targetSdk = 36
        versionCode = 5
        versionName = "1.4"
        // عنوان البوابة اللي بيفتحها التطبيق. غيّره هون فقط.
        buildConfigField("String", "PORTAL_URL", "\"https://portal.datnet-pro.com/me\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-messaging-ktx")
    // نفق الألعاب: مكتبة WireGuard الرسمية لأندرويد — بتدير VpnService + تقييد per-app (ألعاب محددة بس)
    implementation("com.wireguard.android:tunnel:1.0.20230706")
}
