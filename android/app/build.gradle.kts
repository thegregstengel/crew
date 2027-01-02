import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val keystorePropertiesFile = rootProject.file("keystore/keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

fun envOrProp(name: String): String? =
    System.getenv(name) ?: keystoreProperties.getProperty(name)

val crewVersionName: String = System.getenv("CREW_VERSION_NAME")?.removePrefix("v")
    ?: run {
        val tag = providers.exec {
            commandLine("git", "describe", "--tags", "--match", "v2[0-9][0-9][0-9].*", "--exclude", "*-*", "--abbrev=0")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().removePrefix("v").ifEmpty { "2026.12.30" }
        val parts = tag.split('.')
        "${parts[0]}.${parts[1]}.${parts[2]}.${(parts.getOrNull(3)?.toInt() ?: 1) + 1}-dev"
    }

val crewVersionCode: Int = run {
    val match = Regex("""^(\d{4})\.(\d{1,2})\.(\d{1,2})(?:\.(\d))?(?:-(dev|(?:alpha|beta|rc)\.(\d{1,2})))?$""")
        .matchEntire(crewVersionName)
        ?: error("Version '$crewVersionName' is not a valid Crew version")
    val (year, month, day, sameDay, suffix, pre) = match.destructured
    val preRelease = when {
        suffix == "dev" -> 0
        suffix.isEmpty() -> 99
        else -> pre.toInt().coerceIn(1, 98)
    }
    val date = (year.toInt() - 2000) * 10_000 + month.toInt() * 100 + day.toInt()
    date * 1_000 + (sameDay.toIntOrNull() ?: 1) * 100 + preRelease
}

val syncWaterwayPacks by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("generated/waterwayAssets"))
    from(rootProject.file("../waterways")) {
        include("*/waterway.json")
        include("*/models/**")
        include("*/preview.*")
        into("waterways")
    }
}

android {
    namespace = "app.crewrower"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.crewrower.crew"
        minSdk = 29
        targetSdk = 34
        versionCode = crewVersionCode
        versionName = crewVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        buildConfigField(
            "String",
            "RELEASES_API",
            "\"https://api.github.com/repos/thegregstengel/crew/releases\"",
        )
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(syncWaterwayPacks)
        }
    }

    signingConfigs {
        val storeFilePath = envOrProp("CREW_KEYSTORE_FILE")
        val storePassword = envOrProp("CREW_KEYSTORE_PASSWORD")
        val keyAlias = envOrProp("CREW_KEY_ALIAS")
        val keyPassword = envOrProp("CREW_KEY_PASSWORD")

        if (storeFilePath != null && storePassword != null && keyAlias != null && keyPassword != null) {
            create("release") {
                storeFile = rootProject.file(storeFilePath)
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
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
        buildConfig = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

tasks.named("preBuild") {
    dependsOn(syncWaterwayPacks)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Google Filament PBR 3D engine + glTF 2.0 rigged model loader + runtime material compiler
    val filamentVersion = "1.82.0"
    implementation("com.google.android.filament:filament-android:$filamentVersion")
    implementation("com.google.android.filament:gltfio-android:$filamentVersion")
    implementation("com.google.android.filament:filament-utils-android:$filamentVersion")
    implementation("com.google.android.filament:filamat-android:$filamentVersion")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
