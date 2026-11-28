plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * Origin of the edge gateway (PRIV-2: the app holds no API keys), one Gradle property per build type:
 * `marea.edgeBaseUrl` for debug (default: the local `wrangler dev` server as the emulator sees the host) and
 * `marea.edgeBaseUrlRelease` for release (https only, no default: an unconfigured release build sends nothing
 * and shows the calm "not available" state).
 */
fun edgeBaseUrl(property: String, default: String, requireHttps: Boolean): String {
    val url = providers.gradleProperty(property).getOrElse(default).trim().trimEnd('/')
    require(url.isEmpty() || Regex("""https?://[A-Za-z0-9.\-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~/\-]*)?""").matches(url)) {
        "$property must be an http(s) URL, was '$url'"
    }
    require(!requireHttps || url.isEmpty() || url.startsWith("https://")) { "$property must use https" }
    return url
}

/**
 * Release signing, read from Gradle properties kept outside the repository (for example in
 * `~/.gradle/gradle.properties`): `marea.signing.storeFile` (a PKCS12 keystore), `marea.signing.keyAlias` and
 * `marea.signing.passwordFile` (a file holding the store and key password). With none of them set the release build
 * stays unsigned, as before; a partial setup fails the build instead of producing an APK signed with the wrong key.
 */
val releaseSigning: Map<String, String>? = run {
    val names = listOf("storeFile", "keyAlias", "passwordFile")
    val values = names.associateWith { providers.gradleProperty("marea.signing.$it").orNull?.trim().orEmpty() }
    when {
        values.values.all { it.isEmpty() } -> null
        values.values.any { it.isEmpty() } -> error(
            "Release signing is missing: ${values.filterValues { it.isEmpty() }.keys.joinToString { "marea.signing.$it" }}",
        )
        else -> values
    }
}

android {
    namespace = "com.ayudaendo.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.ayudaendo.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        releaseSigning?.let { signing ->
            create("release") {
                val password = file(signing.getValue("passwordFile")).readText().trim()
                storeFile = file(signing.getValue("storeFile"))
                storeType = "PKCS12"
                storePassword = password
                keyAlias = signing.getValue("keyAlias")
                keyPassword = password
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "EDGE_BASE_URL", "\"${edgeBaseUrl("marea.edgeBaseUrl", "http://10.0.2.2:8787", requireHttps = false)}\"")
        }
        release {
            buildConfigField("String", "EDGE_BASE_URL", "\"${edgeBaseUrl("marea.edgeBaseUrlRelease", "", requireHttps = true)}\"")
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    testOptions {
        unitTests {
            // Robolectric needs merged resources (strings, fonts) to render Compose UI on the JVM.
            isIncludeAndroidResources = true
            // AppDatabaseMigrationTest builds old database versions from the exported schema history.
            all { it.systemProperty("room.schemaDir", "$projectDir/schemas") }
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

/**
 * P7-S1: the app bundles the curated knowledge content straight from `shared/contracts/catalog/knowledge/` as the
 * `knowledge/` assets folder. No copy is kept in `android/`; every build reads the single source of truth.
 */
abstract class BundleKnowledgeAssets : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun bundle() {
        files.sync {
            from(source) { include("*.json") }
            into(output.dir("knowledge"))
        }
    }
}

val bundleKnowledgeAssets = tasks.register<BundleKnowledgeAssets>("bundleKnowledgeAssets") {
    source.set(rootProject.layout.projectDirectory.dir("shared/contracts/catalog/knowledge"))
    output.set(layout.buildDirectory.dir("generated/knowledgeAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleKnowledgeAssets, BundleKnowledgeAssets::output)
    }
}

room {
    // Exported schemas are versioned so every future migration can be tested against the real history.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlite)
    implementation(libs.sqlcipher.android)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.mlkit.text.recognition)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
