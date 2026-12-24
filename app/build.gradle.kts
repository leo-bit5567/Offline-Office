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
        applicationId = "org.example.officeshell.office.qa"
        minSdk = 31
        targetSdk = 36
        versionCode = 9
        versionName = "0.9.0-ui-development"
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
        val assets = listOf("docx","sheet","deck","odt","ods","pdf").map {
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
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyPublicSeedInputs) }

// Internal QA: enforce the reviewed selected graph in every named app configuration.
apply(from = rootProject.file("gradle/verify-app-graphs.gradle"))
