import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.imageio.ImageIO

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin")
}

// No map dependency or key in the default build. "verify" type-checks the
// integration without a credential and cannot initialize a map.
val locationMaps = providers.gradleProperty("yujian.amap").orElse("off").get()
require(locationMaps in setOf("off", "verify", "enabled"))
val locationSdk = locationMaps != "off"
// Only trusted Main CI provisions this private temporary directory.
val locationQa = providers.environmentVariable("YUJIAN_MAP_QA_DIR").orNull?.let(::File)
fun qaValue(name: String) = requireNotNull(locationQa).resolve(name).readText()
if (locationQa != null) require(locationMaps == "enabled" && System.getenv("GITHUB_ACTIONS") == "true")
val locationKey = if (locationMaps == "enabled") {
    // Explicit opt-in only. Never pass the Android key on the command line.
    val localKey = File(System.getProperty("user.home"), ".config/yujian/amap.key")
    if (locationQa != null) qaValue("android") else providers.environmentVariable("YUJIAN_AMAP_ANDROID_KEY")
        .orElse(providers.fileContents(rootProject.layout.projectDirectory.file(localKey.absolutePath)).asText)
        .orNull?.trim()
        ?.takeIf { it.matches(Regex("[a-zA-Z0-9]{32}")) }
        ?: error("An authorized Android SDK key is required for this signing identity")
} else ""

fun v101Env(k: String) = providers.environmentVariable(k).orNull.orEmpty()
val v101OnGithub = v101Env("GITHUB_ACTIONS") == "true"
val v101Sha = v101Env("GITHUB_SHA")
val v101Push = v101OnGithub &&
    v101Env("GITHUB_EVENT_NAME") == "push" &&
    v101Env("GITHUB_REPOSITORY") == "pan277942135/Yujian_App_Aistudio" &&
    v101Env("GITHUB_REF") == "refs/heads/codex/fish-recognition-flow" &&
    v101Env("GITHUB_WORKFLOW") == "Android CI" &&
    v101Sha.matches(Regex("[a-f0-9]{40}")) &&
    v101Env("SOURCE_SHA") == v101Sha &&
    run {
        val event = file(v101Env("GITHUB_EVENT_PATH"))
        if (!event.isFile) return@run false
        val payload = groovy.json.JsonSlurper().parseText(event.readText()) as Map<*, *>
        val head = payload["head_commit"] as? Map<*, *>
        payload["after"] == v101Sha && head?.get("id") == v101Sha &&
            (head?.get("message") as? String)?.contains("[v101-huawei-all-on]") == true
    }
val v101Dev = !v101OnGithub && v101Env("CI") != "true" &&
    providers.gradleProperty("yujian.v101Qa").orNull == "true"
val v101Qa = v101Push || v101Dev
val v101Flags = listOf("R14_REALM", "R161_REVEAL", "R22", "R22_OBSERVE", "R22_TEXTURE",
    "R22_RIM", "R22_GLINT", "R262", "R262_SCENES")
val v101Revision = v101Env("SOURCE_SHA")
if (v101Qa) {
    val head = providers.exec {
        workingDir(rootDir)
        commandLine("git", "rev-parse", "HEAD")
    }.standardOutput.asText.get().trim()
    require(v101Revision.matches(Regex("[a-f0-9]{40}")) && v101Revision == head)
}

fun quotedBuildConfig(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
apply(from = rootProject.file("gradle/mobile-origin.gradle"))
val origins = extra["mobileOrigins"] as Map<*, *>
val userApiBaseUrl = origins["api"] as String
val feedbackBaseUrl = origins["feedback"] as String
val feedbackIngestKey = origins["ingest"] as String
val fishKnowledgeBaseUrl = origins["knowledge"] as String

// Acceptance ABI trimming is opt-in: `-PyujianAcceptanceAbi=arm64-v8a` (or
// YUJIAN_ACCEPTANCE_ABI=arm64-v8a). Empty means "package every ABI the dependencies ship",
// which is what the emulator/runtime jobs need.
val acceptanceAbiFilters: List<String> = (
    providers.gradleProperty("yujianAcceptanceAbi")
        .orElse(providers.environmentVariable("YUJIAN_ACCEPTANCE_ABI")).orNull
        ?.split(',')
        ?.map(String::trim)
        ?.filter(String::isNotEmpty)
        ?: emptyList()
    )

val v101Abi = if (v101Push) "arm64-v8a" else acceptanceAbiFilters.singleOrNull().orEmpty()
val v101Root = layout.buildDirectory.dir("generated/v101/debug")
if (v101Qa) {
    require(v101Abi in setOf("x86_64", "arm64-v8a"))
    val receipt = groovy.json.JsonOutput.toJson(mapOf(
        "source" to v101Revision, "applicationId" to "com.yujian.ai.uiv2.v101qa",
        "abi" to v101Abi, "variant" to "debug", "defaultMs" to 6200, "V101_QA" to true,
        "flags" to v101Flags.associateWith { true }
    ))
    val output = v101Root.get().asFile
    val generate = tasks.register("generateV101Diagnostics") {
        inputs.property("receipt", receipt)
        outputs.dir(output)
        doLast {
            fun emit(path: String, value: String) {
                output.resolve(path).apply { parentFile.mkdirs(); writeText(value) }
            }
            emit("assets/v101/receipt.json", receipt)
            emit("res/values/v101.xml", """<resources><string name="app_name">渔见·全效验收 V10.1</string></resources>""")
            val icon = """<vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
                <path android:fillColor="#07545C" android:pathData="M0,0H108V108H0Z"/>
                <path android:fillColor="#FFE26E" android:pathData="M22,34H35L45,60L55,34H68L51,75H39Z M72,34H83V75H72Z"/>
                </vector>"""
            for (name in listOf("ic_launcher", "ic_launcher_round")) {
                for (qualifier in listOf("anydpi", "anydpi-v26", "anydpi-v33")) {
                    emit("res/mipmap-$qualifier/$name.xml", icon)
                }
            }
        }
    }
    tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(generate) }
}

android {
    sourceSets.getByName("main").kotlin.srcDir(if (locationSdk) "src/amap/java" else "src/noMap/java")
    if (locationMaps == "enabled") {
        buildTypes.getByName("debug").buildConfigField("String", "LOCATION_MAP_KEY", quotedBuildConfig(locationKey))
    }
    namespace = "com.yujian.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yujian.ai.uiv2"
        if (locationSdk) buildConfigField("String", "LOCATION_MAP_KEY", quotedBuildConfig(""))
        val sourceRevision = providers.environmentVariable("SOURCE_SHA")
            .orElse(providers.environmentVariable("BUILD_SHA"))
            .orElse(providers.environmentVariable("GITHUB_SHA"))
            .orElse("LOCAL_UNVERIFIED")
        val buildTimestampUtc = providers.environmentVariable("BUILD_TIMESTAMP_UTC")
            .orElse(Instant.now().truncatedTo(ChronoUnit.DAYS).toString())
        val emptyLogin = providers.gradleProperty("yujian.emptyLogin").orNull?.toBooleanStrict() ?: true
        buildConfigField("boolean", "EMPTY_LOGIN", emptyLogin.toString())
        buildConfigField("String", "SOURCE_REVISION", quotedBuildConfig(sourceRevision.get()))
        buildConfigField("String", "BUILD_TIMESTAMP_UTC", quotedBuildConfig(buildTimestampUtc.get()))
        minSdk = 24
        buildConfigField("boolean", "V101_QA", "false")
        buildConfigField("boolean", "R37_QA", "false")
        targetSdk = 35
        versionCode = 6
        versionName = "2.3.3-orb-wake-v1.1-20261103"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // Huawei acceptance builds restrict packaged native libraries to an explicit ABI list
        // at build time (no post-signing APK surgery). The universal build stays the default so
        // emulator/runtime jobs keep their x86_64 libraries.
        if (acceptanceAbiFilters.isNotEmpty()) {
            ndk {
                abiFilters.clear()
                abiFilters.addAll(acceptanceAbiFilters)
            }
        }
        buildConfigField("String", "MOBILE_BACKEND_SHA", quotedBuildConfig(origins["sha"] as String))
        buildConfigField("String", "FEEDBACK_BASE_URL", quotedBuildConfig(feedbackBaseUrl))
        buildConfigField("String", "FEEDBACK_INGEST_KEY", quotedBuildConfig(feedbackIngestKey))
        buildConfigField("String", "FISH_KNOWLEDGE_BASE_URL", quotedBuildConfig(fishKnowledgeBaseUrl))
        buildConfigField("String", "USER_API_BASE_URL", quotedBuildConfig(userApiBaseUrl))
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }

    if (v101Qa) {
        sourceSets.getByName("debug") {
            assets.srcDir(v101Root.get().dir("assets").asFile)
            res.srcDir(v101Root.get().dir("res").asFile)
        }
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            if (locationQa != null) {
                storeFile = locationQa.resolve("qa.store")
                storePassword = qaValue("store")
                keyAlias = qaValue("alias")
                keyPassword = qaValue("entry")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "R37_QA", providers.gradleProperty("yujian.r37Qa").orNull?.toBooleanStrict()?.toString() ?: "false")
            if (v101Qa) {
                applicationIdSuffix = ".v101qa"
                ndk.abiFilters.clear()
                ndk.abiFilters.add(v101Abi)
                buildConfigField("boolean", "V101_QA", "true")
            }
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        release {
            isMinifyEnabled = true
            // Only the isolated QA diagnostic may disable resource shrinking.
            isShrinkResources = !(providers.gradleProperty("yujianQaReleaseSigning").orNull == "true" &&
                providers.gradleProperty("yujianQaDisableResourceShrink").orNull == "true")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // CI acceptance builds use the CI debug key. Normal releases retain their own signing configuration.
            if (providers.gradleProperty("yujianQaReleaseSigning").orNull == "true") {
                if (locationQa != null) {
                    buildConfigField("String", "LOCATION_MAP_KEY", quotedBuildConfig(locationKey))
                }
                signingConfig = signingConfigs.getByName("debugConfig")
            }
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = true
    }

    // MediaPipe resolves the Interactive Segmenter bundle through Android assets.
    // Keep .task entries uncompressed so AssetManager.openFd can mmap the model.
    androidResources {
        noCompress += "task"
    }
}

val magicTouchTaskBundle = layout.projectDirectory.file(
    "src/main/assets/models/magic_touch_v2_int8.task",
).asFile
val magicTouchTaskParts = (0..3).map { index ->
    rootProject.file("build-support/magictouch-assets/magic_touch_v2_int8.task.part-%02d".format(index))
}
val materializeMagicTouchTaskBundle by tasks.registering {
    group = "build setup"
    description = "Reassembles and verifies the pinned MagicTouch V2 task asset."
    inputs.files(magicTouchTaskParts)
    outputs.file(magicTouchTaskBundle)
    outputs.upToDateWhen { false }
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        val temporary = Files.createTempFile(
            magicTouchTaskBundle.parentFile.toPath(),
            "magic-touch-v2-",
            ".task",
        )
        try {
            Files.newOutputStream(temporary).buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                magicTouchTaskParts.forEach { part ->
                    check(part.isFile) { "Missing pinned MagicTouch model part: ${part.path}" }
                    part.inputStream().buffered().use { input ->
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            totalBytes += count
                        }
                    }
                }
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            check(totalBytes == 30_525_312L) {
                "MagicTouch model byte count mismatch: $totalBytes"
            }
            check(actualSha == "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03") {
                "MagicTouch model SHA-256 mismatch: $actualSha"
            }
            Files.move(
                temporary,
                magicTouchTaskBundle.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
tasks.named("preBuild").configure {
    dependsOn(materializeMagicTouchTaskBundle)
}

secrets {
    propertiesFileName = ".env"
    defaultPropertiesFileName = ".env.example"
    ignoreList.add("YUJIAN_.*")
}

dependencies {
    if (locationSdk) {
        // The 10+ map artifacts have no x86_64 library. Never force the
        // recognition runtime through ARM translation on x86_64 emulators.
        val sdk = if (acceptanceAbiFilters.isEmpty() || "x86_64" in acceptanceAbiFilters) {
            listOf("com.amap.api:3dmap:9.8.3", "com.amap.api:search:9.7.1")
        } else {
            listOf("com.amap.api:3dmap-location-search:11.3.300_loc11.3.300_sea9.8.1")
        }
        if (locationMaps == "enabled") {
            listOf("debug", "release").forEach { variant ->
                tasks.register("verifyLocation" + variant.replaceFirstChar { it.uppercase() }) {
                    val runtime = configurations.named(variant + "RuntimeClasspath")
                    doLast {
                        val resolved = runtime.get().incoming.resolutionResult.allComponents
                            .mapNotNull { it.moduleVersion }.filter { it.group == "com.amap.api" }
                            .map { it.toString() }.toSet()
                        check(resolved == sdk.toSet()) { "LOCATION_SDK_MISMATCH" }
                        println("LOCATION_RUNTIME " + resolved.sorted())
                    }
                }
            }
        }
        sdk.forEach { if (locationMaps == "enabled") implementation(it) else compileOnly(it) }
    }
    implementation(project(":application-core"))
    implementation(project(":magictouch-runtime"))
    implementation(project(":recognition-domain"))
    implementation(project(":recognition-runtime"))
    implementation(project(":waterlight-renderer"))
    implementation(project(":recognition-ui"))
    implementation(project(":recognition-result-ui"))
    val composeBom = platform("androidx.compose:compose-bom:2025.01.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-video:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.gms:play-services-base:18.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    // P1-02 A/B hook: production default stays 1.29.0. Build the 1.31.1 candidate with
    // -PyujianOrtVersion=1.31.1 into a separate APK; never load both natives in one process.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:${project.providers.gradleProperty("yujianOrtVersion").getOrElse("1.29.0")}")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

// Generate only the pinned local badge catalog. No docs directory in APK assets.
val badgeSource = rootProject.layout.projectDirectory.dir("docs/achievements/AC_DEV_01_02")
val badgeGenerator = rootProject.layout.projectDirectory.file("scripts/generate_badges.py")
for (variant in listOf("debug", "release")) {
    val suffix = variant.replaceFirstChar { it.uppercase() }
    val destination = layout.buildDirectory.dir("generated/badges/$variant/assets")
    val generate = tasks.register<Exec>("generate${suffix}Badges") {
        inputs.file(badgeGenerator)
        inputs.files(badgeSource.file("AC_V1.zip"), badgeSource.file("R22_96.zip"))
        inputs.files((0..16).map { badgeSource.file("R22_512.zip.part-" + it.toString().padStart(2, '0')) })
        inputs.property("variant", variant)
        outputs.dir(destination)
        outputs.cacheIf { true }
        commandLine("python3", "-I", badgeGenerator.asFile, badgeSource.asFile, destination.get().asFile, variant)
    }
    android.sourceSets.getByName(variant).assets.srcDir(destination.get().asFile)
    tasks.matching { it.name == "pre${suffix}Build" }.configureEach { dependsOn(generate) }
}
