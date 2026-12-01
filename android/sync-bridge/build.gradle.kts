plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.mooncakecmd.rpghardcore.syncbridge"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}

// Copia o motor de sincronização (sync-engine.js + teleproto/) da RAIZ do repo (fonte única,
// compartilhada com o site -- ver CLAUDE.md/plano) pra dentro dos assets deste módulo, antes de
// cada build. host.html/bridge.js na mesma pasta são escritos à mão (código do app de verdade) e
// nunca são tocados por esta task -- só sync-engine.js/teleproto/ são gitignored como cópia.
val repoRoot = rootProject.projectDir.parentFile!!
val syncAssetsDir = layout.projectDirectory.dir("src/main/assets/sync")

val copySyncEngineAssets by tasks.registering(Copy::class) {
    from(repoRoot) {
        include("sync-engine.js", "teleproto/teleproto.min.js", "teleproto/LICENSE")
    }
    into(syncAssetsDir)
}

tasks.named("preBuild") {
    dependsOn(copySyncEngineAssets)
}
