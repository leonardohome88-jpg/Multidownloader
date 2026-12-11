import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.cyberconexion.multidownloader"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.cyberconexion.multidownloader"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }

    // Firma fija para que cada APK nuevo se instale encima del anterior.
    // La llave NO va en el repositorio: se lee de android/keystore.properties (local, ignorado por git)
    // o de variables de entorno (secretos de GitHub Actions). Si no hay llave, se usa la firma de prueba.
    val props = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val llave = (props.getProperty("storeFile") ?: System.getenv("MD_KEYSTORE_FILE"))?.let { file(it) }
    val hayLlave = llave != null && llave.exists()
    signingConfigs {
        if (hayLlave) create("cyber") {
            storeFile = llave
            storePassword = props.getProperty("storePassword") ?: System.getenv("MD_KEYSTORE_PASSWORD")
            keyAlias = props.getProperty("keyAlias") ?: System.getenv("MD_KEY_ALIAS") ?: "multidownloader"
            keyPassword = props.getProperty("keyPassword") ?: System.getenv("MD_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hayLlave) signingConfigs.getByName("cyber") else signingConfigs.getByName("debug")
        }
    }

    // Un APK por tipo de procesador (si no, pesaría el triple)
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { compose = true }

    // yt-dlp, Python, QuickJS y ffmpeg se ejecutan como programas: deben quedar extraídos
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
    }
}

// Código de versión distinto por procesador (requisito de los splits)
val abiCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86_64" to 4)
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters.find { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }?.identifier
            val base = android.defaultConfig.versionCode ?: 1
            if (abi != null) output.versionCode.set(base * 10 + (abiCodes[abi] ?: 0))
        }
    }
}

dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    val bom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
