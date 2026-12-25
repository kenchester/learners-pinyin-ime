plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.learnerspinyin.ime"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.learnerspinyin.ime"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.5.0"
    }
    // Release signing comes from the environment so no key or password is ever committed.
    // Without LEARNERS_KEYSTORE the release build is simply unsigned.
    signingConfigs {
        System.getenv("LEARNERS_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("LEARNERS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LEARNERS_KEY_ALIAS")
                keyPassword = System.getenv("LEARNERS_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
}

// The dictionary is generated, not committed. The first build downloads the sources and builds it (a few minutes,
// needs Python 3 and an internet connection); later builds reuse the file.
val dictionaryFile = layout.projectDirectory.file("src/main/assets/learner_dict.sqlite").asFile
val buildDictionary by tasks.registering(Exec::class) {
    onlyIf { !dictionaryFile.exists() }
    workingDir = rootDir
    val python = if (org.gradle.internal.os.OperatingSystem.current().isWindows) "python" else "python3"
    commandLine(python, "-I", "scripts/build_dict.py")
}
val checkDictionary by tasks.registering {
    dependsOn(buildDictionary)
    doLast {
        if (!dictionaryFile.exists()) {
            throw GradleException("Dictionary missing. Install Python 3 from python.org, then build again.")
        }
    }
}
tasks.named("preBuild") { dependsOn(checkDictionary) }
