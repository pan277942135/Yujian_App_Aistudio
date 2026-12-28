import java.time.Instant
import java.time.temporal.ChronoUnit

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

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

fun quotedBuildConfig(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.yujian.ai.recognition.ui"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        buildConfigField("boolean", "V101_QA", "false")
        val waitGlow = providers.gradleProperty("yujian.waitGlow").orNull?.toBooleanStrict() ?: true
        buildConfigField("boolean", "WAIT_GLOW", waitGlow.toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testApplicationId = "com.yujian.ai.recognition.ui.test"
        for (flag in listOf("r262", "r262.scenes", "r22", "r22.observe", "r22.texture", "r22.rim", "r22.glint")) {
            val value = providers.gradleProperty("yujian.$flag").orNull?.toBooleanStrict() ?: false
            buildConfigField("boolean", flag.uppercase().replace('.', '_'), value.toString())
        }
        val sourceRevision = providers.environmentVariable("SOURCE_SHA")
            .orElse(providers.environmentVariable("BUILD_SHA"))
            .orElse(providers.environmentVariable("GITHUB_SHA"))
            .orElse("LOCAL_UNVERIFIED")
        val buildTimestampUtc = providers.environmentVariable("BUILD_TIMESTAMP_UTC")
            .orElse(Instant.now().truncatedTo(ChronoUnit.DAYS).toString())
        buildConfigField("String", "SOURCE_REVISION", quotedBuildConfig(sourceRevision.get()))
        buildConfigField("String", "BUILD_TIMESTAMP_UTC", quotedBuildConfig(buildTimestampUtc.get()))
        buildConfigField("int", "VERSION_CODE", "6")
        buildConfigField("String", "VERSION_NAME", quotedBuildConfig("2.3.3-orb-wake-v1.1-20261103"))
    }

    buildTypes {
        getByName("debug") {
            val reveal = providers.gradleProperty("yujian.r161").orNull?.toBooleanStrict() ?: true
            buildConfigField("boolean", "R161_REVEAL", reveal.toString())
            val enabled = providers.gradleProperty("yujian.r14").orNull?.toBooleanStrict() ?: true
            buildConfigField("boolean", "R14_REALM", enabled.toString())
            if (v101Qa) {
                buildConfigField("boolean", "V101_QA", "true")
                for (name in v101Flags) buildConfigField("boolean", name, "true")
            }
        }
        getByName("release") {
            buildConfigField("boolean", "R14_REALM", "false")
            buildConfigField("boolean", "R161_REVEAL", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    api(project(":application-core"))
    api(project(":recognition-domain"))
    api(project(":recognition-runtime"))
    api(project(":magictouch-runtime"))
    api(project(":waterlight-renderer"))

    val composeBom = platform("androidx.compose:compose-bom:2025.01.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
