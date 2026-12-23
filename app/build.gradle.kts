plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.shadow.nocturne"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.shadow.nocturne"
        minSdk = 31
        targetSdk = 37
        versionCode = 80
        versionName = "1.80"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        // Как release (оптимизация, та же скорость), но с диагностикой: для отчётов с телефона.
        // Ставится поверх release (тот же ключ и applicationId), данные приложения сохраняются.
        create("diag") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    // Диагностика лежит в src/diag/java: её берут сборки diag (по имени) и debug (здесь). В release вместо неё src/release.
    sourceSets {
        getByName("debug").kotlin.directories += "src/diag/java"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

// Отчёты компилятора Compose (стабильность и пропуск перекомпозиций):
// ./gradlew :app:assembleRelease -PcomposeReports=true
// Результат: app/build/compose_reports и app/build/compose_metrics.
composeCompiler {
    if (project.findProperty("composeReports") == "true") {
        reportsDestination.set(layout.buildDirectory.dir("compose_reports"))
        metricsDestination.set(layout.buildDirectory.dir("compose_metrics"))
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
}