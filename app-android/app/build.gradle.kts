import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Keystore permanent partagé par toutes les applications Agnelli.
// Monté en lecture seule par la chaîne de compilation du serveur ; le mot de passe
// ne vit que sur le serveur. Absent -> repli sur la clé de débogage.
val signature = Properties().apply {
    val f = file("/keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}


// Adresse privée du Store (avec sa clé) : lue sur le serveur de compilation, jamais dans les sources.
val magasin = Properties().apply {
    val f = file("/keystore/magasin.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Clé de l'API Radio France : même principe, jamais dans les sources ni dans le dépôt.
val radiofrance = Properties().apply {
    val f = file("/keystore/radiofrance.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Édition publique (dépôt GitHub Pagnelli/podnotes) : true dans la copie publique, posé par
// publication/publier-podnotes.py. Autre nom d'application (elle s'installe à côté de celle de la maison),
// ni magasin privé ni clé Radio France compilée, assistant au premier lancement, réglages prudents.
val editionPublique = true

android {
    namespace = "org.agnelli.podnotes"
    compileSdk = 34

    defaultConfig {
        applicationId = if (editionPublique) "org.agnelli.podnotes.libre" else "org.agnelli.podnotes"
        minSdk = 26
        targetSdk = 34
        versionCode = 24
        versionName = "1.8"
        // le téléphone est un arm64 ; les autres architectures doubleraient l'APK pour rien
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("boolean", "EDITION_PUBLIQUE", "$editionPublique")
        // vide hors du serveur, et toujours vide dans l'édition publique (mises à jour par les Releases GitHub)
        buildConfigField("String", "MAGASIN", "\"${if (editionPublique) "" else magasin.getProperty("magasin", "")}\"")
        // vide hors du serveur, et toujours vide dans l'édition publique (chacun peut saisir sa clé dans les réglages)
        buildConfigField("String", "RADIO_FRANCE", "\"${if (editionPublique) "" else radiofrance.getProperty("radiofrance", "")}\"")
    }

    // bibliothèques natives compressées dans l'APK : téléchargement deux fois plus léger
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }

    signingConfigs {
        if (signature.containsKey("storeFile")) {
            create("agnelli") {
                storeFile = file(signature.getProperty("storeFile"))
                storePassword = signature.getProperty("storePassword")
                keyAlias = signature.getProperty("keyAlias")
                keyPassword = signature.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 : indispensable avec Compose (taille et fluidité) ; règles dans proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("agnelli") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            // lambdas compilées en classes, comme avant Kotlin 2 : le code natif (sherpa-onnx) retrouve leur méthode invoke
            freeCompilerArgs.add("-Xlambdas=class")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")

    val bom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // IA locale : moteur LiteRT-LM de Google (Gemma 4, Qwen3)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.17.1")

    // IA distante : kit officiel d'Anthropic pour Claude (Gemini, Mistral et ChatGPT passent par de simples requêtes web)
    implementation("com.anthropic:anthropic-java:2.63.0")
}
