plugins {
    id("com.android.application")
}

// Numéro de build fourni par GitHub Actions (-PversionCode=...). 1 pour un build local.
val numeroBuild = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

// Clé de signature fournie par le workflow (voir CLAUDE.md). Ne jamais en changer.
val cleFichier: String? = System.getenv("SIGNING_STORE_FILE")

android {
    namespace = "io.github.choulio0.tvaccueil"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.choulio0.tvaccueil"
        minSdk = 28
        targetSdk = 34
        versionCode = numeroBuild
        versionName = "0.1.$numeroBuild"
        // Le dépôt GitHub où la TV cherche ses mises à jour (-Pdepot=compte/depot pour une copie du projet).
        manifestPlaceholders["depot"] = project.findProperty("depot") ?: "Choulio-0/tv-accueil-apk"
        // Le nom de la version (-Pnom=…), pris dans le journal des nouveautés ; vide = seulement le numéro.
        manifestPlaceholders["nom"] = project.findProperty("nom") ?: ""
    }

    signingConfigs {
        create("release") {
            if (cleFichier != null) {
                storeFile = file(cleFichier)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (cleFichier != null) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Le build s'arrête si du code demande un Android plus récent que minSdk ; rien d'autre n'est vérifié.
        checkOnly += "NewApi"
        fatal += "NewApi"
    }
}
