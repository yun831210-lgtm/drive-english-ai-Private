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
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "EMBED_CLAUDE", "\"${hideKey(System.getenv("EMBED_CLAUDE_KEY") ?: "")}\"")
        buildConfigField("String", "EMBED_OPENAI", "\"${hideKey(System.getenv("EMBED_OPENAI_KEY") ?: "")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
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

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
}
