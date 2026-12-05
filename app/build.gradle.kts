import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.androidx.room)
}

// L'URL du projet Supabase et la clé publishable vivent dans local.properties, jamais dans le code
// source. Ces deux valeurs sont publiques par conception (la sécurité repose sur le RLS), mais
// restent propres à ce projet. Absentes (CI, autre machine), elles valent une chaîne vide.
val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        FileInputStream(localPropertiesFile).use { load(it) }
    }
}

// Identifiants du keystore de release : absents en configuration debug et en CI, donc chargés de
// façon optionnelle (un simple assembleDebug n'a pas besoin de ce fichier).
val keystoreProperties = Properties().apply {
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    if (keystorePropertiesFile.exists()) {
        FileInputStream(keystorePropertiesFile).use { load(it) }
    }
}

android {
    namespace = "fr.cklla.feuillet"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "fr.cklla.feuillet"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "SUPABASE_URL",
            "\"${localProperties.getProperty("SUPABASE_URL", "")}\"",
        )
        buildConfigField(
            "String",
            "SUPABASE_PUBLISHABLE_KEY",
            "\"${localProperties.getProperty("SUPABASE_PUBLISHABLE_KEY", "")}\"",
        )
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"${localProperties.getProperty("GOOGLE_WEB_CLIENT_ID", "")}\"",
        )
    }

    signingConfigs {
        // Défini seulement si keystore.properties existe : assembleRelease reste possible ailleurs
        // (CI, autre machine) sans configuration de signature, tant qu'on ne publie pas depuis là.
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                // storeFile : chemin absolu, ou relatif à la racine du dépôt (là où vit keystore.properties).
                fun required(key: String) = requireNotNull(keystoreProperties.getProperty(key)) {
                    "keystore.properties : la clé « $key » est absente"
                }
                storeFile = rootProject.file(required("storeFile"))
                storePassword = required("storePassword")
                keyAlias = required("keyAlias")
                keyPassword = required("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystoreProperties.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        // java.time (années de lecture, récap annuel) n'existe nativement qu'à partir de l'API 26,
        // alors que l'app vise l'API 24.
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Un build de release signé est un build publiable : sans l'URL du projet, la clé publishable et
// l'identifiant client Google, il s'installerait mais ne pourrait ni se connecter ni rien
// synchroniser. Le build non signé (CI) reste possible sans elles.
if (keystoreProperties.isNotEmpty()) {
    val missing = listOf("SUPABASE_URL", "SUPABASE_PUBLISHABLE_KEY", "GOOGLE_WEB_CLIENT_ID")
        .filter { localProperties.getProperty(it).isNullOrBlank() }
    if (missing.isNotEmpty()) {
        tasks.matching { it.name == "preReleaseBuild" }.configureEach {
            doFirst {
                throw GradleException("Valeurs absentes de local.properties pour un build signé : ${missing.joinToString()}")
            }
        }
    }
}

// Room génère le schéma de la base dans ce dossier à chaque compilation : permet de suivre les
// migrations de schéma dans le temps.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Persistance locale (cache hors ligne)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Injection de dépendances
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Envoi des écritures en attente (survit à un processus tué, attend le réseau)
    implementation(libs.androidx.work.runtime.ktx)

    // Serveur : PostgREST pour les lectures et écritures, Realtime pour le signal de changement, Functions pour les Edge Functions
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.functions)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.hilt.navigation.compose)

    // Connexion Google : sélecteur de compte système, puis échange du jeton contre une session Supabase
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Réseau : recherche dans les catalogues de livres (le suivi lui-même vit dans Room et Supabase).
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.converter.moshi)
    implementation(libs.moshi.kotlin)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
