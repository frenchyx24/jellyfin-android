import io.gitlab.arturbosch.detekt.Detekt
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.detekt)
    alias(libs.plugins.android.junit5)
}

val nflixBrandingDir: File = layout.buildDirectory.dir("generated/nflix/res").get().asFile

detekt {
    buildUponDefaultConfig = true
    ignoreFailures = true
    config.setFrom(files("$rootDir/detekt.yaml"))
    parallel = true
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        optIn.add("kotlin.RequiresOptIn")
    }
}

android {
    namespace = "org.jellyfin.mobile"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "fr.miracloud.nflix"
        // Google Play needs minSdk 24 (Play auto protection); the Mira store APK keeps the catalog value.
        minSdk = (findProperty("nflix.minSdk") as String?)?.toInt() ?: libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionName = project.getVersionName()
        versionCode = getVersionCode(versionName!!)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // libVLC ships ~25 MB of native code per ABI: phones only need the two ARM ones.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        manifestPlaceholders["appAuthRedirectScheme"] = "fr.miracloud.nflix"
        buildConfigField("String", "NFLIX_SERVER_URL", "\"https://nflix.miracloud.fr\"")
        buildConfigField("String", "MIRA_ISSUER", "\"https://auth.miracloud.fr/application/o/nflix-android/\"")
        buildConfigField("String", "MIRA_CLIENT_ID", "\"C20bjJuhP51n0vq4j4lsKsuIeWkJGA4hnchvz99V\"")
    }

    signingConfigs {
        val keystoreFile = getProperty("keystore.file")
        val keystorePassword = getProperty("keystore.password")
        val signingKeyAlias = getProperty("signing.key.alias")
        val signingKeyPassword = getProperty("signing.key.password")

        if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = keystorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                // v1 stays for minSdk 23; v2 + v3 are what modern Android checks.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    dependenciesInfo {
        includeInBundle = false
        includeInApk = false
    }

    // Library metadata in META-INF is not covered by the v1 JAR signature (apksigner warns).
    // None of it is read at runtime; META-INF/services stays for ServiceLoader.
    packaging {
        jniLibs.pickFirsts += "lib/*/libc++_shared.so"
        // Compressed native libs: libVLC would otherwise add ~100 MB to the APK (store upload limit).
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += listOf(
                "META-INF/*.version",
                "META-INF/androidx/**",
                "META-INF/version-control-info.textproto",
                "META-INF/com/android/build/gradle/app-metadata.properties",
            )
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            vcsInfo.include = false
        }

        getByName("debug") {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    flavorDimensions += "variant"
    productFlavors {
        register("libre") {
            dimension = "variant"
            buildConfigField("boolean", "IS_PROPRIETARY", "false")
            buildConfigField("boolean", "STORE_UPDATES", "true")
        }
        register("proprietary") {
            dimension = "variant"
            buildConfigField("boolean", "IS_PROPRIETARY", "true")
            buildConfigField("boolean", "STORE_UPDATES", "true")
            isDefault = true
        }
        // Google Play build: same features as proprietary, but updates come from Play only
        // (no self-update prompt pointing to the Mira store).
        register("play") {
            dimension = "variant"
            buildConfigField("boolean", "IS_PROPRIETARY", "true")
            buildConfigField("boolean", "STORE_UPDATES", "false")
            // Play automatic protection requires API 24+.
            minSdk = 24
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    androidResources {
        generateLocaleConfig = true
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        lintConfig = file("$rootDir/android-lint.xml")
        abortOnError = false
        sarifReport = true
        checkDependencies = true
    }

    room {
        schemaDirectory("$projectDir/schemas")
    }

    // Nflix branding overlay: flavor resources override the upstream Jellyfin ones
    sourceSets {
        getByName("proprietary").res.srcDir(nflixBrandingDir)
        getByName("libre").res.srcDir(nflixBrandingDir)
        getByName("play").res.srcDir(nflixBrandingDir)
        getByName("play").java.srcDir("src/proprietary/java")
        getByName("play").kotlin.srcDir("src/proprietary/java")
    }
}

val generateNflixBranding by tasks.registering {
    val logo = rootProject.file("branding/nflix_logo.b64")
    val mainRes = file("src/main/res")
    inputs.file(logo)
    inputs.dir(mainRes)
    outputs.dir(nflixBrandingDir)
    doLast { NflixBranding.generate(logo, mainRes, nflixBrandingDir) }
}

tasks.named("preBuild") { dependsOn(generateNflixBranding) }

base.archivesName.set("nflix-android-v${project.getVersionName()}")

dependencies {
    val proprietaryImplementation by configurations
    val playImplementation by configurations

    // Kotlin
    implementation(libs.bundles.coroutines)
    implementation(libs.kotlin.serialization.json)
    // QR codes for Family invite links (pure Java, no Play Services)
    implementation("com.google.zxing:core:3.5.3")

    // Core
    implementation(libs.bundles.koin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime)
    coreLibraryDesugaring(libs.androiddesugarlibs)

    // Lifecycle
    implementation(libs.bundles.androidx.lifecycle)

    // UI
    implementation(libs.google.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.webkit)
    implementation("net.openid:appauth:0.11.1")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation(libs.modernandroidpreferences)

    // Jetpack Compose
    implementation(libs.bundles.compose)

    // Network
    val sdkVersion = findProperty("sdk.version")?.toString()
    implementation(libs.jellyfin.sdk) {
        // Change version if desired
        when (sdkVersion) {
            "local" -> version { strictly(JellyfinSdk.LOCAL) }
            "snapshot" -> version { strictly(JellyfinSdk.SNAPSHOT) }
            "unstable-snapshot" -> version { strictly(JellyfinSdk.SNAPSHOT_UNSTABLE) }
        }
    }
    implementation(libs.bundles.coil)
    implementation(libs.lottie.compose)
    // Pin the transitive OkHttp (Coil, Media3, Jellyfin SDK) to the latest stable release
    implementation(libs.okhttp)

    // Media
    implementation(libs.androidx.media)
    implementation(libs.androidx.mediarouter)
    implementation(libs.bundles.androidx.media3)
    implementation(libs.videolan.libvlc)
    proprietaryImplementation(libs.androidx.media3.cast)
    proprietaryImplementation(libs.bundles.playservices)
    playImplementation(libs.androidx.media3.cast)
    playImplementation(libs.bundles.playservices)
    implementation(libs.libass.media)

    // Room
    implementation(libs.bundles.androidx.room)
    ksp(libs.androidx.room.compiler)

    // Performance: baseline profile installer (src/main/baseline-prof.txt), leak detection in debug only
    implementation(libs.androidx.profileinstaller)
    debugImplementation(libs.leakcanary)

    // Monitoring
    implementation(libs.slf4j.timber)
    implementation(libs.timber)

    // Testing
    testImplementation(libs.junit.api)
    testRuntimeOnly(libs.junit.engine)
    testImplementation(libs.bundles.kotest)
    testImplementation(libs.mockk)
    // Robolectric Compose UI tests (JUnit4, run on the JUnit Platform through the vintage engine)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testRuntimeOnly(libs.junit.vintage.engine)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.bundles.androidx.test)

    // Formatting rules for detekt
    detektPlugins(libs.detekt.formatting)
}

tasks {
    withType<Detekt> {
        reports {
            sarif.required.set(true)
        }
    }

    // Testing
    withType<Test> {
        useJUnitPlatform()
        testLogging {
            events(
                org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
                org.gradle.api.tasks.testing.logging.TestLogEvent.STANDARD_ERROR,
                org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED
            )
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
        }
    }

    register("versionTxt") {
        doLast {
            val path = layout.buildDirectory.file("version.txt").get().asFile

            val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
            println("Writing [$versionString] to $path")
            path.writeText("$versionString\n")
        }
    }
}
