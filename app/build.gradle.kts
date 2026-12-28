import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "org.example.officeshell"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        // The complete-app acceptance build has a distinct identity so it cannot
        // overwrite an existing owner installation or its private recovery files.
        val ownerBuild = providers.gradleProperty("officeOwnerBuild").map { it == "true" }.orElse(false).get()
        val fullAppTest = providers.gradleProperty("officeFullAppTest").map { it == "true" }.orElse(false).get()
        check(!(ownerBuild && fullAppTest)) { "Choose one application identity" }
        applicationId = when { fullAppTest -> "org.example.officeshell.office.fulltest"; ownerBuild -> "org.example.officeshell.office"; else -> "org.example.officeshell.office.qa" }
        manifestPlaceholders["officeAppLabel"] = if (fullAppTest) "Offline Office (Full test)" else "Offline Office"
        minSdk = 31
        targetSdk = 36
        versionCode = when { fullAppTest -> 101; ownerBuild -> 100; else -> 9 }
        versionName = when { fullAppTest -> "1.0.1-full-test"; ownerBuild -> "1.0.0"; else -> "0.9.0-ui-development" }
        providers.gradleProperty("officeAbi").orNull?.let { abi -> ndk { abiFilters.add(abi) } }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
        }
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.compose.ui:ui:1.9.4")
    implementation("androidx.compose.foundation:foundation:1.9.4")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}

// This public source-only snapshot deliberately omits unreviewed editor/native inputs.
// Fail closed instead of building an apparently usable APK with empty editors.
val verifyPublicSeedInputs = tasks.register("verifyPublicSeedInputs") {
    doLast {
        val assets = listOf("docx","sheet","deck","odt","ods","pdf","pdfcraft").map {
            layout.projectDirectory.dir("src/main/assets/$it").asFile
        }
        val libs = listOf("arm64-v8a","x86_64").flatMap { abi ->
            listOf("libpdfium.so","libofflinepdf.so").map {
                layout.projectDirectory.file("src/main/jniLibs/$abi/$it").asFile
            }
        }
        check(assets.all { it.isDirectory && it.walkTopDown().any { f -> f.isFile } } &&
            libs.all { it.isFile } &&
            layout.projectDirectory.dir("src/test/resources").asFile.isDirectory) {
            "Public source-only snapshot: reviewed editor/native/fixture inputs omitted. See docs/BUILD.md; do not bypass license and provenance review."
        }
        // The upstream PDFCraft route must never silently be packaged without its exact
        // offline, source-built engine and notices. Verify bytes, not just directory presence.
        val receipt = groovy.json.JsonSlurper().parse(rootProject.file("tools/pdfcraft-product/ANDROID-RUNTIME-MANIFEST.json")) as Map<*, *>
        val stage = layout.projectDirectory.dir("src/main/assets/pdfcraft").asFile
        val expected = mutableMapOf<String, Map<*, *>>()
        (receipt["runtime_files"] as Map<*, *>).forEach { (name, metadata) -> expected[name as String] = metadata as Map<*, *> }
        (receipt["notices"] as Map<*, *>).forEach { (name, metadata) -> expected["licenses/" + (name as String)] = metadata as Map<*, *> }
        check(stage.walkTopDown().filter { it.isFile }.map { it.relativeTo(stage).invariantSeparatorsPath }.toSet() == expected.keys) { "PDFCraft exact staged path inventory mismatch" }
        expected.forEach { (name, meta) ->
            val input = stage.resolve(name)
            check(input.length() == (meta["bytes"] as Number).toLong()) { "PDFCraft staged size mismatch: $name" }
            val digest = MessageDigest.getInstance("SHA-256")
            input.inputStream().use { stream -> val buffer = ByteArray(65536); while (true) { val n = stream.read(buffer); if (n < 0) break; if (n > 0) digest.update(buffer, 0, n) } }
            check(digest.digest().joinToString("") { "%02x".format(it) } == meta["sha256"]) { "PDFCraft staged hash mismatch: $name" }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyPublicSeedInputs) }

// Internal QA: enforce the reviewed selected graph in every named app configuration.
apply(from = rootProject.file("gradle/verify-app-graphs.gradle"))
