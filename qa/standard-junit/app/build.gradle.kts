plugins { id("com.android.application") }
android {
 namespace="qa.officeshell.labqa.junit"
 compileSdk=36
 buildToolsVersion="36.0.0"
 defaultConfig { applicationId="qa.officeshell.labqa.junit"; minSdk=31; targetSdk=35; versionCode=1; versionName="1.0" }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 buildTypes { release { isMinifyEnabled=false } }
 packaging { resources { excludes += setOf("META-INF/LICENSE.md","META-INF/LICENSE-notice.md","META-INF/DEPENDENCIES","META-INF/NOTICE","META-INF/LICENSE") } }
}
dependencies {
 implementation("androidx.test:runner:1.6.2")
 implementation("androidx.test.ext:junit:1.2.1")
 implementation("androidx.test.uiautomator:uiautomator:2.3.0")
 implementation("junit:junit:4.13.2")
}

// Pin every resolved module configuration; missing lock state is an error.
dependencyLocking {
    lockAllConfigurations()
    lockMode.set(org.gradle.api.artifacts.dsl.LockMode.STRICT)
}
