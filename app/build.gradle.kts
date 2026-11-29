import java.util.Properties
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Sunset modification, 2026-10-02: ship the actual license and dated notices.
val legalAssetsDir = layout.buildDirectory.dir("generated/legalAssets")
val copyLegalNotices = tasks.register<Copy>("copyLegalNotices") {
    from(rootProject.file("LICENSE"), rootProject.file("NOTICE.md"),
        rootProject.file("docs/build-source.md"), rootProject.file("docs/license-audit.md"), rootProject.file("docs/google-sans-OFL.txt"))
    into(legalAssetsDir.map { it.dir("legal") })
}

// подпись релиза: keystore.properties в корне (в git не попадает, см. .gitignore);
// без него релиз собирается неподписанным
val signProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val canSign = signProps.getProperty("storeFile")?.let { rootProject.file(it).isFile } == true

// Engine guest files: every kernel carries its own copy of most of them (473 MB, 110 MB of it different, all stored
// uncompressed because of their names). The APK gets each content once, compressed, as assets/blobs/<sha1>, plus
// assets/engines.idx ("path<TAB>sha1<TAB>size"); the app reads them through core/EngineAssets.kt
val engineSrc = file("src/main/assets/engines")
val engineOut = layout.buildDirectory.dir("generated/engineAssets")
val packEngines = tasks.register("packEngines") {
    inputs.dir(engineSrc)
    outputs.dir(engineOut)
    doLast {
        val o = engineOut.get().asFile
        o.deleteRecursively()
        File(o, "blobs").mkdirs()
        val idx = StringBuilder()
        // dot files (.gitkeep in the still empty engines/*-x86 directories) are placeholders, not engine files
        engineSrc.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.sortedBy { it.invariantSeparatorsPath }.forEach { f ->
            val sha = MessageDigest.getInstance("SHA-1").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
            val b = File(o, "blobs/$sha")
            if (!b.exists()) f.copyTo(b)
            val rel = f.relativeTo(engineSrc).path.replace('\\', '/')
            idx.append("engines/$rel\t$sha\t${f.length()}\n")
        }
        File(o, "engines.idx").writeText(idx.toString())
    }
}
tasks.named("preBuild") { dependsOn(packEngines) }

val previewRun = providers.gradleProperty("previewRun").orNull?.toInt()?.also {
    require(it in 1..9999) { "Preview run must be between 1 and 9999" }
}

val googleSansRes = layout.buildDirectory.dir("generated/googleSansRes")
val prepareGoogleSans = tasks.register("prepareGoogleSans") {
    val target = googleSansRes.map { it.file("font/google_sans.ttf") }
    inputs.property("revision", "5026800714d07231937d92eb4cceabf06e05d74e")
    outputs.file(target)
    doLast {
        val url = URI("https://raw.githubusercontent.com/google/fonts/5026800714d07231937d92eb4cceabf06e05d74e/ofl/googlesans/GoogleSans%5BGRAD%2Copsz%2Cwght%5D.ttf").toURL()
        val connection = url.openConnection().apply { connectTimeout = 15000; readTimeout = 30000 }
        val bytes = connection.getInputStream().use { it.readBytes() }
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
        check(digest.digest(bytes).joinToString("") { "%02x".format(it) } == "a5e76cc713206f1cfe9a7fc31cc1b6f035034d81") { "Google Sans integrity check failed" }
        val output = target.get().asFile
        output.parentFile.mkdirs()
        output.writeBytes(bytes)
    }
}
tasks.named("preBuild") { dependsOn(prepareGoogleSans) }

android {
    sourceSets["main"].res.srcDir(googleSansRes)
    namespace = "app.aemu"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.aemu.plus" // Modified for AEmulator Plus, 2026-10-04: single variant, no clone
        minSdk = 26
        // 28: гостевые бинарники запускаются из каталога данных приложения (W^X для targetSdk>=29)
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 28
        versionCode = previewRun?.let { 317 * 10000 + it } ?: 317
        versionName = "0.0.0.3.17" + (previewRun?.let { ".$it" } ?: "") // <AEmulator base>.<Plus release>
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (canSign) create("release") {
            storeFile = rootProject.file(signProps.getProperty("storeFile"))
            storePassword = signProps.getProperty("storePassword")
            keyAlias = signProps.getProperty("keyAlias")
            keyPassword = signProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (canSign) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ""
            // тот же ключ, что у релиза: отладочная сборка ставится поверх без потери образов
            if (canSign) signingConfig = signingConfigs.getByName("release")
        }
    }

    // skinAssets/skins: the device skin themes bundled with the app (see VmThemes.skins)
    sourceSets["main"].assets.setSrcDirs(listOf(engineOut, legalAssetsDir, file("src/main/skinAssets")))

    packaging {
        // исполняемые файлы движка лежат как lib*.so и должны распаковываться на диск
        jniLibs { useLegacyPackaging = true }
    }

    androidResources {
        noCompress += listOf("payload", "tar", "gz", "so", "img")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
            optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.11.00")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3:1.5.0-alpha16")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.tukaani:xz:1.10")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.github.junrar:junrar:8.1.1")
    implementation("org.brotli:dec:0.1.2")
    implementation("net.lingala.zip4j:zip4j:2.11.6")
    implementation("com.github.luben:zstd-jni:1.5.7-4@aar")
    implementation("org.anarres.lzo:lzo-commons:1.0.6")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test-junit"))
}

tasks.named("preBuild") { dependsOn(copyLegalNotices) }

tasks.register<Copy>("copyReleaseApks") {
    dependsOn("assembleRelease")
    val v = android.defaultConfig.versionName
    from(layout.buildDirectory.dir("outputs/apk/release")) {
        include("*.apk")
        rename { "AEmulator-Plus-app.aemu.plus.apk" }
    }
    into(rootProject.layout.projectDirectory.dir("release-apks/$v"))
}
