import java.security.MessageDigest
import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing. Nothing secret lives in the repo (it is public). Each value is read, in order, from:
//   1. an environment variable            MRT_<PROFILE>_KEYSTORE, ..._KEYSTORE_PASSWORD, ..._KEY_ALIAS, ..._KEY_PASSWORD
//   2. a Gradle property                  mrt.<profile>.keystore, .keystorePassword, .keyAlias, .keyPassword
//      (put these in ~/.gradle/gradle.properties on the signing machine, never in this repo)
//   3. an untracked keystore.properties   same keys as 2, at the repo root (gitignored + blocked by scan-secrets.sh)
// Profiles:
//   UPLOAD = Play upload key (bundleRelease for Play). Default; unchanged env names.
//   APP    = app signing key (the key registered with Play App Signing), used for sideload APKs.
// Pick one with -Pmrt.releaseSigning=app (or MRT_RELEASE_SIGNING=app). The default profile falls back to an
// unsigned release build when its values are missing, so CI and forks still build; an explicitly
// requested APP profile fails instead, so a sideload build is never silently unsigned.
val localSigningProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(profile: String, envSuffix: String, propSuffix: String): String? {
    val key = "mrt.${profile.lowercase()}.$propSuffix"
    return System.getenv("MRT_${profile}_$envSuffix")?.takeIf { it.isNotBlank() }
        ?: providers.gradleProperty(key).orNull?.takeIf { it.isNotBlank() }
        ?: localSigningProps.getProperty(key)?.takeIf { it.isNotBlank() }
}
data class MrtSigning(val profile: String, val storeFile: File, val storePass: String, val alias: String, val keyPass: String)
fun signingProfile(profile: String): MrtSigning? {
    val store = signingValue(profile, "KEYSTORE", "keystore")
    val storePass = signingValue(profile, "KEYSTORE_PASSWORD", "keystorePassword")
    val alias = signingValue(profile, "KEY_ALIAS", "keyAlias")
    val keyPass = signingValue(profile, "KEY_PASSWORD", "keyPassword")
    if (store == null || storePass == null || alias == null || keyPass == null) return null
    val f = file(store)
    return if (f.isFile) MrtSigning(profile, f, storePass, alias, keyPass) else null
}
val releaseSigningProfile: String = (providers.gradleProperty("mrt.releaseSigning").orNull
    ?: System.getenv("MRT_RELEASE_SIGNING") ?: "upload").trim().uppercase()
require(releaseSigningProfile in setOf("UPLOAD", "APP")) { "mrt.releaseSigning must be 'upload' or 'app'" }
val releaseSigning: MrtSigning? = signingProfile(releaseSigningProfile)
if (releaseSigningProfile == "APP" && releaseSigning == null) {
    throw GradleException(
        "mrt.releaseSigning=app but the APP signing values are missing or the keystore file does not exist. " +
            "Set MRT_APP_KEYSTORE / MRT_APP_KEYSTORE_PASSWORD / MRT_APP_KEY_ALIAS / MRT_APP_KEY_PASSWORD " +
            "(or mrt.app.* in ~/.gradle/gradle.properties). See docs/SIDELOAD.md.",
    )
}

android {
    namespace = "com.movieroulettetuesday.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // Matches the iOS bundle id (com.movieroulettetuesday.app).
        applicationId = "com.movieroulettetuesday.app"
        minSdk = 26
        targetSdk = 36
        // versionCode: monotonically increasing integer, +1 for every build uploaded to Play (never reused).
        // 1 is the held 1.0.0 AAB (7d85952). 2 is the signed 1.0.2 AAB (dbba62d). 3 is 1.1. 4 is 1.1.1.
        // 5 was the first unpublished 1.2 APK. 6 was 1.2 after the If you like this subtitle change.
        // 7 is 1.2 after onboarding picks in Rewatch Favorites.
        // 8 is 1.3.
        // versionName: semantic version shown to users (MAJOR.MINOR.PATCH). See docs/NOTES.md.
        versionCode = 9
        versionName = "1.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // App Functions (Android 16 / androidx.appfunctions) stay behind this flag. The default
        // is OFF: the Jetpack library needs compileSdk 37, and a preview artifact must never
        // break the flag-off build. See app/src/appfunctions/README.md.
        val wantAppFunctions = providers.gradleProperty("mrt.appFunctions")
            .orElse(providers.environmentVariable("MRT_APP_FUNCTIONS"))
            .orElse("false")
            .map { it.equals("true", ignoreCase = true) }
            .get()
        if (wantAppFunctions) {
            throw GradleException(
                "mrt.appFunctions=true is not supported while compileSdk is 36. " +
                    "App Functions requires compileSdk 37 (https://developer.android.com/ai/appfunctions/add-appfunctions). " +
                    "See app/src/appfunctions/README.md. The default flag-off build does not depend on androidx.appfunctions.",
            )
        }
        buildConfigField("boolean", "APP_FUNCTIONS_ENABLED", "false")

        // Community (polls + listener ratings + in-app suggestions), backed by the shared
        // Cloudflare Workers Phase A API. Defaults to the live *.workers.dev endpoint; set
        // MRT_COMMUNITY_URL to override (or "" to disable community features in a build).
        val communityUrl = (providers.environmentVariable("MRT_COMMUNITY_URL").orNull
            ?: "https://mrt-community.themrtpodcast.workers.dev").trim().trimEnd('/')
        require(communityUrl.isEmpty() || (communityUrl.startsWith("https://") && communityUrl.none { it == '"' || it == '\\' || it.isWhitespace() })) {
            "MRT_COMMUNITY_URL must be empty or an https URL"
        }
        buildConfigField("String", "MRT_COMMUNITY_URL", "\"$communityUrl\"")
    }

    signingConfigs {
        releaseSigning?.let { cfg ->
            create("mrtRelease") {
                storeFile = cfg.storeFile
                storePassword = cfg.storePass
                keyAlias = cfg.alias
                keyPassword = cfg.keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseSigning != null) {
                signingConfig = signingConfigs.getByName("mrtRelease")
                logger.lifecycle("MRT: release build signed with the ${releaseSigning.profile} key profile.")
            } else {
                logger.lifecycle("MRT: ${releaseSigningProfile} signing values not set; release build will be unsigned.")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The app ships English only: drop library translations (ML Kit, AppSearch, Material) from resources.arsc.
    androidResources {
        localeFilters += "en"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    lint {
        abortOnError = true
        checkDependencies = true
        warningsAsErrors = false
        // Newer-library-version nags are informational only; versions live in libs.versions.toml.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        // targetSdk 36 is a deliberate choice (Play requirement for new apps; Matthew 2026-10-21).
        disable += "OldTargetApi"
    }
}

kotlin {
    jvmToolchain(17)
}

// Robolectric's Android 15+ (API 35/36) runtime jars need Java 21; app code still targets Java 17.
tasks.withType<Test>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    maxHeapSize = "2g"
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    // The vector tests read shared/ directly: re-run them whenever the pinned contract changes.
    inputs.dir(rootProject.layout.projectDirectory.dir("shared")).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("sharedContract")
    // Robolectric 4.17 + API 36 touches FileDescriptor internals.
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
    // ScreenshotTour renders PNGs only when asked: ./gradlew testDebugUnitTest -Pmrt.screenshots=/abs/dir --tests '*ScreenshotTour*'
    val screenshots = providers.gradleProperty("mrt.screenshots").orElse("")
    inputs.property("mrtScreenshots", screenshots)
    systemProperty("mrt.screenshots", screenshots.get())
    val usabilityScreenshots = providers.gradleProperty("mrt.usability.screenshots").orElse("")
    inputs.property("mrtUsabilityScreenshots", usabilityScreenshots)
    systemProperty("mrt.usability.screenshots", usabilityScreenshots.get())
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.window.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.glance.appwidget)
    // AppSearch: platform storage on API 31+ (system / Pixel device search). Loaded at runtime
    // through CatalogIndexer; failures are swallowed. No Play-services storage dependency.
    implementation(libs.androidx.appsearch)
    implementation(libs.androidx.appsearch.platform.storage)
    // ML Kit GenAI Prompt (Gemini Nano / AICore). On-device only, never a cloud fallback. Called through
    // MlKitSuggestionModel’s reflective client and MlKitNLSearchModel (1.1 NL search), both guarded so a
    // missing AICore never crashes the app.
    implementation(libs.mlkit.genai.prompt)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.glance.appwidget.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

// ---------------------------------------------------------------------------------------------
// Shared cross-platform contract (mrt-shared). One source: the pinned copy in ../shared, refreshed
// only by scripts/sync-shared.sh and checked against shared/SHA256SUMS on every build. When the
// mrt-shared folder exists on this machine, a stale pinned copy fails the build.
// Constants in shared/data/*.json are turned into Kotlin (SharedContract.kt) at build time.
// ---------------------------------------------------------------------------------------------
val sharedDir = rootProject.layout.projectDirectory.dir("shared")
val externalSharedDir: String = providers.environmentVariable("MRT_SHARED_DIR").orNull ?: "/workspace/mrt-shared"

/** mrt-shared root files pinned beside data/, test-vectors/ and wsiw/ (1.1 NL search question cases; also named in the task class). */
val rootSharedFiles = listOf("nl-search-test-cases.json")

abstract class VerifySharedContract : DefaultTask() {
    @get:InputDirectory abstract val pinnedDir: DirectoryProperty
    @get:Input abstract val externalDir: Property<String>
    /** The mrt-shared JSON files themselves, so editing mrt-shared re-runs the check (never "up to date"). */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val externalFiles: ConfigurableFileCollection
    @get:OutputFile abstract val stamp: RegularFileProperty

    private fun sha256Hex(f: File): String =
        MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { b -> "%02x".format(b) }

    @TaskAction
    fun run() {
        val root = pinnedDir.get().asFile
        val external = File(externalDir.get())
        val sums = File(root, "SHA256SUMS").readLines().filter { it.isNotBlank() }.associate {
            val (hash, path) = it.split(Regex("\\s+"), limit = 2)
            path.trim() to hash
        }
        val onDisk = root.walkTopDown().filter { it.isFile && (it.extension == "json" || it.relativeTo(root).invariantSeparatorsPath == "backend/openapi.yaml") }
            .map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
        if (onDisk != sums.keys) throw GradleException("shared/: ${onDisk - sums.keys} / ${sums.keys - onDisk} not matching SHA256SUMS")
        if (File(external, "test-vectors").isDirectory) {
            val ext = external.walkTopDown().filter { it.isFile && (it.extension == "json" || it.relativeTo(external).invariantSeparatorsPath == "backend/openapi.yaml") }
                .map { it.relativeTo(external).invariantSeparatorsPath }
                .filter {
                    it.startsWith("data/") || it.startsWith("test-vectors/") || it.startsWith("wsiw/") || it == "nl-search-test-cases.json" ||
                        (it.startsWith("personalization/") && it.count { c -> c == '/' } == 1) ||
                        it == "backend/openapi.yaml" || it == "backend/vectors.json"
                }.toSet()
            if (ext != sums.keys) {
                throw GradleException("shared/ is stale vs ${external.path}: missing ${ext - sums.keys}, extra ${sums.keys - ext}. Run scripts/sync-shared.sh.")
            }
        }
        for ((path, hash) in sums) {
            if (sha256Hex(File(root, path)) != hash) throw GradleException("shared/$path does not match SHA256SUMS. Run scripts/sync-shared.sh.")
            val ext = File(external, path)
            if (ext.isFile && sha256Hex(ext) != hash) {
                throw GradleException("shared/$path is stale vs ${external.path}/$path. Run scripts/sync-shared.sh.")
            }
        }
        stamp.get().asFile.writeText(sums.values.sorted().joinToString("\n"))
    }
}

val verifySharedContract = tasks.register<VerifySharedContract>("verifySharedContract") {
    description = "Checks shared/ against shared/SHA256SUMS (and against mrt-shared when present)."
    pinnedDir.set(sharedDir)
    externalDir.set(externalSharedDir)
    externalFiles.from(fileTree(externalSharedDir) { include(listOf("data/**/*.json", "test-vectors/**/*.json", "wsiw/*.json", "personalization/*.json", "backend/openapi.yaml", "backend/vectors.json") + rootSharedFiles) })
    stamp.set(layout.buildDirectory.file("shared-contract/verified.txt"))
}

abstract class GenerateSharedContract : DefaultTask() {
    @get:InputDirectory abstract val dataDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    private fun lit(v: Any?): String = when (v) {
        null -> "null"
        is String -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        is Boolean -> v.toString()
        is Int, is Long -> v.toString()
        is java.math.BigInteger -> v.toString()
        is Number -> v.toDouble().toString()
        is List<*> -> when {
            v.isNotEmpty() && v.all { it is Number } -> "doubleArrayOf(" + v.joinToString(", ") { (it as Number).toDouble().toString() } + ")"
            else -> "listOf(" + v.joinToString(", ") { lit(it) } + ")"
        }
        is Map<*, *> -> "mapOf(" + v.entries.joinToString(", ") { "${lit(it.key.toString())} to ${lit(it.value)}" } + ")"
        else -> error("unsupported $v")
    }

    private fun emit(sb: StringBuilder, name: String, map: Map<*, *>, indent: String) {
        sb.append("${indent}object $name {\n")
        for ((k, v) in map.entries.sortedBy { it.key.toString() }) {
            val key = k.toString()
            if (key.startsWith("_")) continue
            val isConst = v is String || v is Boolean || v is Int || v is Long || (v is Number && v !is java.math.BigInteger)
            if (v is Map<*, *> && v.values.any { it is Map<*, *> || it is List<*> }.not() && v.values.all { it is String } && key != "knownCategoryColors") {
                emit(sb, key.replaceFirstChar { it.uppercase() }, v, "$indent    ")
            } else if (v is Map<*, *> && v.values.any { it !is String }) {
                emit(sb, key.replaceFirstChar { it.uppercase() }, v, "$indent    ")
            } else {
                sb.append("$indent    ${if (isConst) "const val" else "val"} $key = ${lit(v)}\n")
            }
        }
        sb.append("$indent}\n")
    }

    @TaskAction
    fun run() {
        val sb = StringBuilder()
        sb.append("// GENERATED from shared/data/*.json (mrt-shared) by :app:generateSharedContract. Do not edit.\n")
        sb.append("@file:Suppress(\"unused\", \"ktlint\")\n\npackage com.movieroulettetuesday.app.shared\n\n")
        val names = mapOf("palette.json" to "SharedPalette", "show.json" to "SharedShow", "spin-sound-track.json" to "SharedSpinTrack", "ball-drop-onsets.json" to "SharedBallDropOnsets")
        for (f in dataDir.get().asFile.listFiles()!!.filter { it.extension == "json" }.sortedBy { it.name }) {
            @Suppress("UNCHECKED_CAST")
            val json = JsonSlurper().parse(f) as Map<String, Any?>
            emit(sb, names[f.name] ?: error("unknown shared data file ${f.name}"), json, "")
            sb.append("\n")
        }
        val out = outputDir.get().asFile.resolve("com/movieroulettetuesday/app/shared")
        out.mkdirs()
        out.resolve("SharedContract.kt").writeText(sb.toString())
    }
}

val generateSharedContract = tasks.register<GenerateSharedContract>("generateSharedContract") {
    dependsOn(verifySharedContract)
    dataDir.set(sharedDir.dir("data"))
    outputDir.set(layout.buildDirectory.dir("generated/shared-contract/kotlin"))
}

// Spin sound: Matthew's recording (approved for this public repo Oct 21, 2026), committed as
// app/src/main/assets/wheel-spin.m4a, byte-identical to the iOS original. Spin timing
// (shared/data/spin-sound-track.json) is only valid for this exact file, so the build checks its sha256.
val spinSoundSha256 = "f9b6db796152c10493ee5c434fc4ef5f68ceaddc5f25a0b40e2491f623a666fd"

abstract class VerifySpinSound : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val sound: RegularFileProperty
    @get:Input abstract val sha256: Property<String>
    @get:OutputFile abstract val stamp: RegularFileProperty

    @TaskAction
    fun run() {
        val bytes = sound.get().asFile.readBytes()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { b -> "%02x".format(b) }
        if (hash != sha256.get()) {
            throw GradleException("${sound.get().asFile.name} sha256 $hash != pinned ${sha256.get()} (mrt-shared ASSETS.md). Sound timing is locked to that file.")
        }
        stamp.get().asFile.writeText(hash)
    }
}

val verifySpinSound = tasks.register<VerifySpinSound>("verifySpinSound") {
    description = "Checks app/src/main/assets/wheel-spin.m4a against the sha256 pinned in mrt-shared ASSETS.md."
    sound.set(layout.projectDirectory.file("src/main/assets/wheel-spin.m4a"))
    sha256.set(spinSoundSha256)
    stamp.set(layout.buildDirectory.file("spin-sound/verified.txt"))
}
generateSharedContract.configure { dependsOn(verifySpinSound) }

// 1.3 Wheel A ball-drop sound, 1.3 re-cut: Matthew picked Candidate 3 ("drop and longer rattle, synced",
// Dec 24, 2026), a real casino recording by YleArkisto / Yle under CC BY 4.0 (credited in Credits & About).
// Committed as app/src/main/res/raw/ball_drop.m4a. Same format and length as the synthesized clip it
// replaces (AAC-LC mono 44.1 kHz, 1.850 s), with the drop synced to the 700 ms first strike, so the
// timing in shared/data/ball-drop-onsets.json (clip start 4.20 s, hops 700/1264/1700 ms) still applies.
// The build checks the clip's sha256 so a different file can't slip in unnoticed.
val ballDropSoundSha256 = "146e1501763602b5b2769902119a2263891a3886209fdd61ba551a8b5250ccf6"

val verifyBallDropSound = tasks.register<VerifySpinSound>("verifyBallDropSound") {
    description = "Checks app/src/main/res/raw/ball_drop.m4a against the pinned Candidate 3 sha256."
    sound.set(layout.projectDirectory.file("src/main/res/raw/ball_drop.m4a"))
    sha256.set(ballDropSoundSha256)
    stamp.set(layout.buildDirectory.file("ball-drop-sound/verified.txt"))
}
generateSharedContract.configure { dependsOn(verifyBallDropSound) }

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(generateSharedContract, GenerateSharedContract::outputDir)
    }
}
