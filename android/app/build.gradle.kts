import com.android.build.api.variant.BuildConfigField
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Dal .env del sito si prendono solo questi valori pubblici (mai .env.local, che può contenere segreti).
val webEnvKeys = setOf(
    "VITE_PUBLIC_URL",
    "ANDROID_FIREBASE_API_KEY",
    "VITE_FIREBASE_DATABASE_URL",
    "VITE_FIREBASE_PROJECT_ID",
    "ANDROID_FIREBASE_APP_ID",
)
val webEnv: Provider<Map<String, String>> =
    providers.fileContents(rootProject.layout.projectDirectory.file("../.env")).asText.orElse("").map { text ->
        text.lineSequence()
            .map { it.trim() }
            .filter { !it.startsWith("#") && '=' in it }
            .map { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'") }
            .filter { (key, value) -> key in webEnvKeys && value.isNotEmpty() }
            .toMap()
    }
val emulatorHost: Provider<String> = providers.gradleProperty("emulatorHost").orElse("10.0.2.2")
// Con gli emulatori anche QR e indirizzi devono restare sul PC: un telefono finirebbe nelle stanze vere.
val localSite: Provider<String> = providers.gradleProperty("publicUrl").orElse(emulatorHost.map { "http://$it:5173" })
val prodFirebase = providers.gradleProperty("firebase").orNull == "prod"

// Firma per Google Play: file e password stanno fuori dal progetto. Senza, la release resta non firmata.
val signing = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties")).asText.orNull?.let { load(it.reader()) }
}

android {
    namespace = "it.indovinoconuna.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "it.indovinoconuna.app"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
    signingConfigs {
        if (!signing.isEmpty) {
            create("play") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("play")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Veloce come quella definitiva ma col pannello di misura, per provarla sulla TV. Non manda statistiche.
        create("prova") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions.unitTests {
        // Robolectric disegna le schermate vere, con i font e le immagini dell'app.
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "1536m"
            // Cartella dove salvare le immagini di TvShotsTest; senza, le schermate si provano soltanto.
            providers.gradleProperty("shots").orNull?.let { dir -> it.systemProperty("shots", dir) }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants { variant ->
    val release = variant.buildType == "release"
    val prod = release || variant.buildType == "prova" || prodFirebase
    fun field(name: String, value: Provider<String>) {
        variant.buildConfigFields?.put(name, value.map { BuildConfigField("String", "\"$it\"", null) })
    }
    fun web(key: String): Provider<String> =
        webEnv.map { it[key] ?: throw GradleException("$key manca nel file .env: serve per le build con Firebase di produzione") }
    // Di serie il debug parla con gli emulatori: la produzione si raggiunge solo chiedendola.
    fun firebase(key: String, demo: String): Provider<String> = if (prod) web(key) else provider { demo }

    field("PUBLIC_URL", if (prod) web("VITE_PUBLIC_URL") else localSite)
    field("FIREBASE_API_KEY", firebase("ANDROID_FIREBASE_API_KEY", "demo"))
    field("FIREBASE_DATABASE_URL", firebase("VITE_FIREBASE_DATABASE_URL", "https://demo-indovino-default-rtdb.firebaseio.com"))
    field("FIREBASE_PROJECT_ID", firebase("VITE_FIREBASE_PROJECT_ID", "demo-indovino"))
    field("FIREBASE_APP_ID", firebase("ANDROID_FIREBASE_APP_ID", "1:1:android:1"))
    field("EMULATOR_HOST", if (prod) provider { "" } else emulatorHost)
    variant.buildConfigFields?.put("STATS", BuildConfigField("boolean", release.toString(), null))
    variant.buildConfigFields?.put("PANEL", BuildConfigField("boolean", (!release).toString(), null))
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.core.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.database)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play)
    implementation(libs.zxing.core)
    implementation(libs.code.scanner)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
}
