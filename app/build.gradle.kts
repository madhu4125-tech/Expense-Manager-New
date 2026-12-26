plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (findProperty("buildNumber") as String?)?.toIntOrNull()

android {
    namespace = "com.madhu.expensemanager"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.madhu.expensemanager"
        if (buildNumber != null) {
            applicationIdSuffix = ".b$buildNumber"
            versionCode = buildNumber
            manifestPlaceholders["appLabel"] = "My Expenses #$buildNumber"
        } else {
            versionCode = 2
            manifestPlaceholders["appLabel"] = "My Expenses"
        }
        minSdk = 26
        targetSdk = 35
        versionName = "2.0"
        resourceConfigurations += setOf("en")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Signed with the runner's generated debug key so each standalone build installs
            // with zero keystore management while staying non-debuggable and R8-shrunk.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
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
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
}
