import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 가족용: GitHub 비공개 저장소의 Secrets(CLAUDE_API_KEY / OPENAI_API_KEY)에 넣은 키를 앱에 넣어 빌드한다.
// 워크플로가 저장소가 비공개일 때만 값을 넘긴다 (공개 저장소면 빈 값 → 키 없는 앱).
// 키는 한눈에 안 보이게 섞기만 한 것이라, APK 파일을 가족 밖으로 보내면 안 된다.
fun hideKey(s: String): String {
    if (s.isBlank()) return ""
    val mix = "DriveEnglishAI-family".toByteArray()
    val b = s.trim().toByteArray()
    return Base64.getEncoder().encodeToString(ByteArray(b.size) { (b[it].toInt() xor mix[it % mix.size].toInt()).toByte() })
}

android {
    namespace = "com.driveenglish.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.driveenglish.ai"
        minSdk = 29
        targetSdk = 35
        // 빌드할 때마다 번호가 올라가야 휴대폰이 "업데이트"로 알아본다
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = run
        versionName = "1.0.$run"
        buildConfigField("String", "EMBED_CLAUDE", "\"${hideKey(System.getenv("EMBED_CLAUDE_KEY") ?: "")}\"")
        // 휴대폰 AI(목소리·듣기) 엔진은 64비트 ARM 휴대폰용만 넣는다 (갤럭시 폴드 등). 앱 크기를 줄이려고.
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "EMBED_OPENAI", "\"${hideKey(System.getenv("EMBED_OPENAI_KEY") ?: "")}\"")
    }

    // 모든 빌드를 같은 키로 서명한다. 빌드마다 키가 바뀌면 휴대폰이 업데이트를 거부한다.
    // (가족용 앱이라 저장소에 둔 서명 키. 스토어 배포용 키가 아님)
    signingConfigs {
        create("family") {
            storeFile = file("signing/family.keystore")
            storePassword = "driveenglish"
            keyAlias = "family"
            keyPassword = "driveenglish"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("family") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("family")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // 앱에 넣은 AI 모델 파일은 압축하지 않는다 (처음 실행 때 빨리 꺼내도록)
    androidResources { noCompress += listOf("onnx", "bin") }
    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties")
        }
    }
}

dependencies {
    // AI: Anthropic(Claude) / OpenAI(ChatGPT) 공식 Java SDK
    implementation("com.anthropic:anthropic-java:3.17.0")
    implementation("com.openai:openai-java:4.119.0")

    // 휴대폰 AI 목소리(Kokoro)·듣기(Whisper): sherpa-onnx (오프라인 음성 엔진, Apache-2.0).
    // AAR 은 빌드 때 워크플로가 GitHub 릴리스에서 app/libs 로 받아 온다 (저장소에는 넣지 않음).
    implementation(files("libs/sherpa-onnx.aar"))
    // 모델 예비 내려받기(.tar.bz2) 풀기
    implementation("org.apache.commons:commons-compress:1.27.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
}
