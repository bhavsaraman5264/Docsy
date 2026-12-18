import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
}

/**
 * Asli upload key `keystore.properties` me (gitignored; storeFile, storePassword, keyAlias, keyPassword). File na ho
 * to release debug key se banti hai, sirf apne phone par testing ke liye. Play par kabhi debug wali mat bhejna.
 */
val uploadKey = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "app.kholo.reader"
    compileSdk = 37

    defaultConfig {
        // Play par pehle upload ke baad yeh kabhi nahi badal sakta. Code ka namespace alag hai aur purana hi rahega.
        applicationId = "app.docvue.reader"
        minSdk = 28
        targetSdk = 36
        // Har nayi build jo phone ya tester tak jaye, isme +1. Report me yahi dikhta hai, isse pata chalta hai ki
        // problem purane version ki hai ya naye ki.
        versionCode = 12
        versionName = "0.1.11"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Docvue server (D:\app-server, settings apps\docvue\wrangler.jsonc), aakhir me / nahi. Bug report "/report" par, debug aur release dono se.
        // Usage ginti sirf release se jati hai (AppContainer), taaki testing ginti me na jude.
        buildConfigField("String", "SERVER_URL", "\"https://docvue-usage.docvue.workers.dev\"")
    }

    androidResources {
        generateLocaleConfig = false
        localeFilters += listOf("en", "hi")
    }

    signingConfigs {
        if (uploadKey != null) {
            create("upload") {
                storeFile = file(uploadKey.getProperty("storeFile"))
                storePassword = uploadKey.getProperty("storePassword")
                keyAlias = uploadKey.getProperty("keyAlias")
                keyPassword = uploadKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName(if (uploadKey != null) "upload" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            // PDF password ke liye sirf AES chahiye. Post-quantum crypto ke ~8 MB tables ka koi kaam nahi.
            excludes += setOf("org/bouncycastle/pqc/**", "org/bouncycastle/x509/**", "META-INF/versions/**")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        checkReleaseBuilds = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Har release ki mapping.txt rakhte hain, warna testers ki crash report wapas padhi nahi jayegi.
// Tester ko naya APK bhejne se pehle versionCode badhana, warna purani zip overwrite ho jayegi.
val archiveReleaseMapping = tasks.register<Zip>("archiveReleaseMapping") {
    // Compose ka merge task R8 ke baad mapping.txt dobara likhta hai, isliye uske baad hi zip banao.
    dependsOn("mergeReleaseComposeMapping")
    from(layout.buildDirectory.file("outputs/mapping/release/mapping.txt"))
    destinationDirectory.set(rootProject.layout.projectDirectory.dir("release-mappings"))
    archiveFileName.set("kholo-${android.defaultConfig.versionName}-${android.defaultConfig.versionCode}.zip")
}

tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    finalizedBy(archiveReleaseMapping)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.androidx.pdf.viewer.fragment)
    implementation(libs.androidx.tracing)
    implementation(libs.datastore.preferences)
    implementation(libs.androidx.core)
    implementation(libs.pdfbox.android)
    // Scanner Google Play Services me chalta hai. App me sirf ~300 KB ka client judta hai.
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.devanagari)
    implementation(libs.mlkit.genai.summarization)
    implementation(libs.mlkit.code.scanner)
    implementation(libs.mlkit.barcode)
    implementation(libs.play.app.update)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20260814")
    testImplementation(libs.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.uiautomator)
    androidTestImplementation(libs.test.ext.junit)
}
