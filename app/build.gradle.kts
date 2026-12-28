import org.gradle.api.GradleException
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.mimir.control"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.mimir.control"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val signingPropsFile = rootProject.file("signing.properties")
    val signingProps = Properties().apply {
        if (signingPropsFile.exists()) {
            signingPropsFile.inputStream().use { load(it) }
        }
    }

    val ksPath = providers.gradleProperty("MIMIR_KEYSTORE_PATH").orNull
        ?: signingProps.getProperty("storeFile")
    val ksPass = providers.gradleProperty("MIMIR_KEYSTORE_PASS").orNull
        ?: signingProps.getProperty("storePassword")
    val kAlias = providers.gradleProperty("MIMIR_KEY_ALIAS").orNull
        ?: signingProps.getProperty("keyAlias")
    val kPass = providers.gradleProperty("MIMIR_KEY_PASS").orNull
        ?: signingProps.getProperty("keyPassword")

    val hasReleaseSigning = !ksPath.isNullOrBlank() &&
        !ksPass.isNullOrBlank() &&
        !kAlias.isNullOrBlank() &&
        !kPass.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                val resolvedFile = file(ksPath!!)
                if (!resolvedFile.exists()) {
                    throw GradleException("Release keystore file not found at: ${resolvedFile.absolutePath}")
                }
                storeFile = resolvedFile
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// Fail loudly if any release build/bundle task runs without release signing credentials
gradle.taskGraph.whenReady {
    val runningReleasePackage = allTasks.any {
        it.project == project && (
            it.name.contains("Release", ignoreCase = false) &&
                (it.name.startsWith("assemble") || it.name.startsWith("package") || it.name.startsWith("bundle"))
            )
    }
    if (runningReleasePackage && android.signingConfigs.findByName("release") == null) {
        throw GradleException(
            "Release build aborted: signing configuration is missing. " +
                "Pass -PMIMIR_KEYSTORE_PATH, -PMIMIR_KEYSTORE_PASS, -PMIMIR_KEY_ALIAS, -PMIMIR_KEY_PASS " +
                "or configure signing.properties."
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.jsch)
    implementation(libs.bcprov)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.test.core)
}
