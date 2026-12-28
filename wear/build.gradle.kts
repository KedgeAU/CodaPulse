import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing is read from outside the repo and only when present, matching :app.
val releaseSigningProperties = Properties().apply {
    val file = File(System.getProperty("user.home"), ".coda-release.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

val gitBuild = dev.coda.buildinfo.GitBuildInfo { args ->
    providers.exec {
        workingDir(rootDir)
        commandLine(listOf("git") + args)
        isIgnoreExitValue = true
    }.standardOutput.asText.get()
}

android {
    namespace = "dev.coda.wear"
    compileSdk = 36
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        // Must match :app's applicationId for tethered Wearable Data Layer sync.
        applicationId = providers.gradleProperty("coda.qaApplicationId").getOrElse("au.kedge.codapulse")
        minSdk = 30
        targetSdk = 36
        versionCode = 43
        versionName = "1.1.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    signingConfigs {
        if (releaseSigningProperties.containsKey("storeFile")) {
            create("release") {
                storeFile = File(releaseSigningProperties.getProperty("storeFile"))
                storePassword = releaseSigningProperties.getProperty("storePassword")
                keyAlias = releaseSigningProperties.getProperty("keyAlias", "coda")
                keyPassword = releaseSigningProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        debug {
            resValue("string", "app_name", providers.gradleProperty("coda.qaLabel").getOrElse("CodaPulse"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material)

    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.tiles.material)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.material)
    implementation(libs.androidx.wear.protolayout.expression)

    implementation(libs.play.services.wearable)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.guava)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    variant.outputs.forEach { it.versionCode.set(gitBuild.debugVersionCode(3)) }
}
