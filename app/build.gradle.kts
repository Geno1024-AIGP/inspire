plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}

import com.geno1024.aigp.inspire.gradle.Versioning
import java.io.File
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

val stamp = Versioning.stamp(rootDir, project)
val commitDate: String = runCatching {
    providers.exec {
        commandLine("git", "show", "-s", "--format=%cI", "HEAD")
    }.standardOutput.asText.get().trim()
}.getOrNull().orEmpty().ifBlank { "unknown" }

// ---- Release signing: env first, then local.properties (git-ignored) ----
val keystoreProps = Properties().apply {
    val lf = File(rootProject.projectDir, "local.properties")
    if (lf.exists()) lf.inputStream().use { load(it) }
}
fun secret(key: String, env: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(key)?.takeIf { it.isNotBlank() }
val releaseStoreFile = secret("keystore.storeFile", "KEYSTORE_STORE_FILE")
val releaseStorePassword = secret("keystore.storePassword", "KEYSTORE_STORE_PASSWORD")
val releaseKeyPassword = secret("keystore.keyPassword", "KEYSTORE_KEY_PASSWORD") ?: releaseStorePassword
val releaseKeyAlias = secret("keystore.keyAlias", "KEYSTORE_KEY_ALIAS") ?: "geno"

android {
    namespace = "com.geno1024.aigp.inspire"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.geno1024.aigp.inspire"
        minSdk = 26
        targetSdk = 36
        versionCode = stamp.versionCode
        versionName = stamp.versionName
        buildConfigField("String", "GIT_COMMIT", "\"${stamp.sha1}\"")
        buildConfigField("String", "BUILD_TIME", "\"$commitDate\"")
        buildConfigField("int", "PACK", stamp.pack)
        buildConfigField("int", "ENV", stamp.env)
    }

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null && releaseStorePassword != null) {
                storeFile = File(releaseStoreFile)
                storePassword = releaseStorePassword
                keyPassword = releaseKeyPassword
                keyAlias = releaseKeyAlias
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))

    implementation(platform("androidx.compose:compose-bom:2025.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")

    testImplementation("junit:junit:4.13.2")
}
