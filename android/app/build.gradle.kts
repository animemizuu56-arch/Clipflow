plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val repositoryRoot = rootProject.projectDir.parentFile
val reactLabDirectory = File(repositoryRoot, "react-lab")
val reactLabAssets = layout.buildDirectory.dir("generated/reactLabAssets")

val buildReactLab by tasks.registering(Exec::class) {
    workingDir(reactLabDirectory)
    commandLine("bash", "-lc", "npm install --no-audit --no-fund && npm run build")
    inputs.files(fileTree(reactLabDirectory) {
        exclude("node_modules/**", "dist/**")
    })
    outputs.dir(File(reactLabDirectory, "dist"))
    doLast {
        val builtIndex = File(reactLabDirectory, "dist/index.html")
        check(builtIndex.isFile) { "React Effect Studio: dist/index.html tidak ditemukan" }
        val html = builtIndex.readText()
        check(!html.contains("/src/main.tsx")) { "React Effect Studio: APK mencoba memuat source TypeScript, bukan bundle produksi" }
        check(html.contains(".js")) { "React Effect Studio: entry JavaScript hasil build tidak ditemukan di index.html" }
        val assets = File(reactLabDirectory, "dist/assets")
        check(assets.isDirectory && assets.listFiles()?.any { it.extension == "js" } == true) {
            "React Effect Studio: bundle JavaScript dist/assets kosong"
        }
        println("React Effect Studio bundle tervalidasi: ${assets.listFiles()?.size ?: 0} aset")
    }
}

val copyReactLabAssets by tasks.registering(Copy::class) {
    dependsOn(buildReactLab)
    from(File(reactLabDirectory, "dist"))
    into(reactLabAssets.map { it.dir("react-lab") })
}

android {
    namespace = "com.affm.clipflow"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.affm.clipflow"
        minSdk = 26
        targetSdk = 36
        versionCode = System.getenv("CLIPFLOW_VERSION_CODE")?.toIntOrNull() ?: (100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0))
        versionName = "3.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("CLIPFLOW_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("CLIPFLOW_STORE_PASSWORD")
                keyAlias = System.getenv("CLIPFLOW_KEY_ALIAS")
                keyPassword = System.getenv("CLIPFLOW_KEY_PASSWORD")
            }
        }
    }

    sourceSets.getByName("main").assets.srcDir(reactLabAssets)

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")
    implementation("androidx.media3:media3-common:1.8.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("com.google.guava:guava:33.4.8-android")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.named("preBuild").configure {
    dependsOn(copyReactLabAssets)
}
