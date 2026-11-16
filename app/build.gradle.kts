import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
}

// Two builds (user plan 2026-10-29, decided 2026-11-03): "play" is the full app with Google's
// services; "fdroid" (package …marmaroty.foss) has none of them. Google's Gradle plugins are applied
// unless every requested task is an F-Droid one, so an F-Droid build never loads them; when they
// are applied (Android Studio, Play builds) they skip the F-Droid variants (see the end of the file).
val fdroidOnly = gradle.startParameter.taskNames.let { tasks ->
    tasks.isNotEmpty() && tasks.all { it.contains("Fdroid", ignoreCase = true) }
}
if (!fdroidOnly) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
    apply(plugin = "com.google.firebase.firebase-perf")
}

// local.properties'ten güvenli key okuma
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}

// Release signing with the user's upload key. keystore.properties (project root, git-ignored)
// holds storeFile, storePassword, keyAlias and keyPassword. Without it the release build is left
// unsigned on purpose: a debug-signed bundle must never reach Play.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !keystoreProps.getProperty(it).isNullOrBlank() }

android {
    namespace = "com.avtgelt.marmaroty"
    // 35+ required: lifecycle-*-compose 2.9.0 (pulled in by navigation 2.9.x)
    // fails checkDebugAarMetadata on anything lower.
    compileSdk = 36

    defaultConfig {
        applicationId = "com.avtgelt.marmaroty"
        minSdk = 24
        targetSdk = 36
        versionCode = 25
        versionName = "4.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        multiDexEnabled = true

        // MARMAROTAY_KEY and CHAT_BASE_URL were only for Chat Sync (removed 2026-10-29); the static
        // key no longer ships in the APK. local.properties may still hold them.
    }

    // "play": the full build with Google's services (Firebase, Play Billing, fused location).
    // "fdroid": none of them; their features are hidden or work without them (src/fdroid).
    // Settings shows DISTRIBUTION.
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            buildConfigField("String", "DISTRIBUTION", "\"play\"")
        }
        create("fdroid") {
            dimension = "store"
            applicationIdSuffix = ".foss"
            versionNameSuffix = "-foss"
            buildConfigField("String", "DISTRIBUTION", "\"fdroid\"")
            // Firebase Performance would otherwise add its calls to this build's classes
            (this as ExtensionAware).extensions.findByName("FirebasePerformance")?.let { perf ->
                perf.javaClass.getMethod("setInstrumentationEnabled", Boolean::class.javaPrimitiveType).invoke(perf, false)
            }
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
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
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn("keystore.properties missing or incomplete: the release build is unsigned")
            }
        }
    }

    // BURASI ÖNEMLİ: Java 17 Ayarı
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    // BURASI DAHA ÖNEMLİ: Kotlin'i zorla 17 yapıyoruz
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        dataBinding = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            // İşte o hatayı susturan sihirli satırlar:
            excludes += "META-INF/native-image/**"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE"
            excludes += "META-INF/LICENSE.txt"
            excludes += "META-INF/license.txt"
            excludes += "META-INF/NOTICE"
            excludes += "META-INF/NOTICE.txt"
            excludes += "META-INF/notice.txt"
            excludes += "META-INF/ASL2.0"
            excludes += "META-INF/*.kotlin_module"
        }
    }
}

// When Google's plugins are loaded, their tasks skip the F-Droid variants (there is no
// google-services.json entry for …marmaroty.foss, and nothing of Firebase is in that build)
if (!fdroidOnly) {
    tasks.configureEach {
        if (name.contains("Fdroid") && (name.contains("GoogleServices") || name.contains("Crashlytics"))) enabled = false
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.cardview) // Catalog'da yok, şimdilik böyle kalsın
    implementation(libs.androidx.webkit)

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")

    // Gson
    implementation("com.google.code.gson:gson:2.10.1")

    // Firebase (Play build only)
    "playImplementation"(platform("com.google.firebase:firebase-bom:32.7.0"))
    "playImplementation"("com.google.firebase:firebase-auth-ktx")
    "playImplementation"("com.google.firebase:firebase-firestore-ktx")
    "playImplementation"("com.google.firebase:firebase-analytics-ktx")
    "playImplementation"("com.google.firebase:firebase-crashlytics-ktx")
    "playImplementation"("com.google.firebase:firebase-perf-ktx")
    "playImplementation"("com.google.firebase:firebase-messaging-ktx")
    "playImplementation"(libs.recaptcha)

    implementation(libs.kotlinx.coroutines.android)

    "playImplementation"("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // Konum: Google's fused location in the Play build; the F-Droid build uses Android's own
    "playImplementation"("com.google.android.gms:play-services-location:21.0.1")

    // Room Database
    val room_version = "2.8.4"
    implementation("androidx.room:room-runtime:$room_version")
    implementation("androidx.room:room-ktx:$room_version")
    kapt("androidx.room:room-compiler:$room_version")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.6.2")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.6.2")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")

    // Google App Actions (Play build only)
    "playImplementation"("androidx.core:core-google-shortcuts:1.1.0")

    // Google Play Billing (Play build only) - v8+ required: BillingClientWrapper.kt uses
    // enableAutoServiceReconnection() and the QueryProductDetailsResult
    // callback shape, both introduced in 8.0.0 (7.1.1 doesn't have them,
    // which is what caused the "Unresolved reference" build errors). Also
    // Google requires v8+ for all app updates starting Aug 31, 2026.
    "playImplementation"("com.android.billingclient:billing-ktx:8.3.0")

    // Swipeable pages (Alarm Distance picker)
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    // Video playback (Alarm Distance picker animations)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // Jetpack Compose was removed on 2026-10-29 with the old automation builder, its only user
}
