import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// sherpa-onnx ships its Kotlin API and native libraries as one AAR on GitHub releases.
// It is ~58 MB, so it is fetched once into app/libs (git-ignored) instead of being committed.
val sherpaOnnxVersion = "2.0.4"
val sherpaOnnxAar = file("libs/sherpa-onnx-$sherpaOnnxVersion.aar")
if (!sherpaOnnxAar.exists()) {
    sherpaOnnxAar.parentFile.mkdirs()
    val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaOnnxVersion/sherpa-onnx-$sherpaOnnxVersion.aar"
    logger.lifecycle("Downloading sherpa-onnx $sherpaOnnxVersion AAR from $url")
    val tmp = File(sherpaOnnxAar.path + ".part")
    URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
    check(tmp.renameTo(sherpaOnnxAar)) { "Could not move $tmp into place" }
}

// Release builds get their version from CI (-PversionCode=… -PversionName=…) so every
// published APK has a higher versionCode than the last, which in-app updates rely on.
val appVersionCode = (findProperty("versionCode") as String?)?.toInt() ?: 2
val appVersionName = (findProperty("versionName") as String?) ?: "0.2.0-dev"

// Release signing key: from environment variables in CI, or signing/keystore.properties
// locally. Neither is in git. Every release must use the same key, or phones refuse the update.
val releaseSigning: Map<String, String>? = run {
    val env = System.getenv()
    if (env["RELEASE_KEYSTORE_PATH"] != null) {
        mapOf(
            "storeFile" to env.getValue("RELEASE_KEYSTORE_PATH"),
            "storePassword" to env.getValue("RELEASE_KEYSTORE_PASSWORD"),
            "keyAlias" to env.getValue("RELEASE_KEY_ALIAS"),
            "keyPassword" to env.getValue("RELEASE_KEY_PASSWORD"),
        )
    } else {
        rootProject.file("signing/keystore.properties").takeIf { it.exists() }?.let { f ->
            val p = Properties().apply { f.inputStream().use(::load) }
            mapOf(
                "storeFile" to rootProject.file("signing/" + p.getProperty("storeFile")).path,
                "storePassword" to p.getProperty("storePassword"),
                "keyAlias" to p.getProperty("keyAlias"),
                "keyPassword" to p.getProperty("keyPassword"),
            )
        }
    }
}

android {
    namespace = "com.vitranslate"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.vitranslate"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        ndk {
            // Mid-range phones from the last several years are all 64-bit ARM; x86_64 keeps the emulator working.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    signingConfigs {
        releaseSigning?.let { cfg ->
            create("release") {
                storeFile = file(cfg.getValue("storeFile"))
                storePassword = cfg.getValue("storePassword")
                keyAlias = cfg.getValue("keyAlias")
                keyPassword = cfg.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Debug builds are signed with a different key, so phones would refuse release updates.
            buildConfigField("String", "UPDATE_MANIFEST_URL", "\"\"")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // Where the app looks for new versions; CI publishes update.json with each release.
            buildConfigField(
                "String",
                "UPDATE_MANIFEST_URL",
                "\"https://github.com/VivekMuralee07/ViTranslate/releases/latest/download/update.json\"",
            )
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        jniLibs.useLegacyPackaging = false
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(files(sherpaOnnxAar))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.translate)
    // Camera translation: CameraX with ML Kit text recognition. The Play services builds keep
    // the APK small; each script's reader downloads once through Google Play services.
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.mlkit.vision)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.mlkit.text.devanagari)
    implementation(libs.mlkit.text.japanese)
    implementation(libs.mlkit.text.korean)
    implementation(libs.commons.compress)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Screenshot tests render the screens on the JVM (Robolectric + Roborazzi). They are slow,
// so they run only with -Pscreenshots, which writes PNGs to docs/screenshots.
tasks.withType<Test>().configureEach {
    if (project.hasProperty("screenshots")) {
        systemProperty("roborazzi.test.record", "true")
        systemProperty("screenshots.dir", rootProject.file("docs/screenshots").path)
        filter.includeTestsMatching("com.vitranslate.screenshots.*")
    } else {
        exclude("**/screenshots/**")
    }
}
