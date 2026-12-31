plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 환경별 설정 값을 환경 변수, .env, local.properties 순서로 찾는다. 항목 설명은 .env.example 참고.
fun parseKeyValues(text: String): Map<String, String> = text.lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
    .associate { line ->
        val value = line.substringAfter('=').trim()
        val quoted = value.length >= 2 && value.first() == value.last() && value.first() in "\"'"
        line.substringBefore('=').trim() to if (quoted) value.substring(1, value.length - 1) else value
    }

val localConfig: Map<String, String> = listOf("local.properties", ".env")
    .map { name ->
        val file = rootProject.layout.projectDirectory.file(name)
        parseKeyValues(providers.fileContents(file).asText.getOrElse(""))
    }
    .fold(emptyMap()) { merged, values -> merged + values.filterValues { it.isNotEmpty() } }

fun configValue(key: String): String =
    providers.environmentVariable(key).orNull?.takeIf { it.isNotBlank() }
        ?: localConfig[key].orEmpty()

val requiredConfigKeys = listOf("API_BASE_URL", "WS_BASE_URL", "SIGNALING_URL")
val optionalConfigKeys = listOf(
    "WHISPER_X_BASE_URL", "STUN_URL", "TURN_URLS", "TURN_USERNAME", "TURN_PASSWORD"
)
val missingConfigKeys = requiredConfigKeys.filter { configValue(it).isBlank() }

// release 빌드는 평문 통신을 차단하므로 암호화된 주소만 쓸 수 있다. 빈 값은 여기서 검사하지 않는다.
val secureSchemes = mapOf(
    "API_BASE_URL" to "https://",
    "WHISPER_X_BASE_URL" to "https://",
    "WS_BASE_URL" to "wss://",
    "SIGNALING_URL" to "wss://"
)
val insecureConfigKeys = secureSchemes.filter { (key, scheme) ->
    val value = configValue(key)
    value.isNotBlank() && !value.startsWith(scheme, ignoreCase = true)
}

if (missingConfigKeys.isNotEmpty()) {
    logger.warn("설정 값이 비어 있어 앱에서 서버에 연결할 수 없습니다: ${missingConfigKeys.joinToString()} (.env.example 참고)")
}

// 휴대폰 안에서 받아쓰는 모델. 공개할 수 없는 파일이므로 저장소 밖에 두고 직접 빌드할 때만 넣는다(README 참고).
// 폴더 안에 on-device-stt/encoder.onnx, decoder.onnx, tokens.txt가 있어야 한다.
val onDeviceSttDir = providers.gradleProperty("onDeviceSttDir").orNull?.takeIf { it.isNotBlank() }?.let(::file)
if (onDeviceSttDir != null) {
    if (providers.environmentVariable("GITHUB_ACTIONS").isPresent) {
        throw GradleException("공개되는 빌드에는 휴대폰 안 받아쓰기 모델을 넣을 수 없습니다.")
    }
    val expected = setOf("encoder.onnx", "decoder.onnx", "tokens.txt").map { "on-device-stt/$it" }.toSet()
    val found = fileTree(onDeviceSttDir).files.map { it.relativeTo(onDeviceSttDir).invariantSeparatorsPath }.toSet()
    if (found != expected) {
        throw GradleException("onDeviceSttDir에는 다음 파일만 있어야 합니다: ${expected.joinToString()}")
    }
}

// 배포용 서명 정보. 없으면 release APK는 서명되지 않은 채로 만들어진다(debug 키로 대신하지 않는다).
val releaseKeystoreFile = configValue("RELEASE_KEYSTORE_FILE")

android {
    namespace = "org.duckdns.dorandoran.callaiassistant"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "org.duckdns.dorandoran.callaiassistant"
        minSdk = 33
        targetSdk = 36
        versionCode = providers.environmentVariable("VERSION_CODE").orNull?.toInt() ?: 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        (requiredConfigKeys + optionalConfigKeys).forEach { key ->
            val literal = configValue(key).replace("\\", "\\\\").replace("\"", "\\\"")
            buildConfigField("String", key, "\"$literal\"")
        }

        buildConfigField("boolean", "ON_DEVICE_STT", "${onDeviceSttDir != null}")

        // NDK 설정
        ndk {
            // 32비트 x86 기기는 지원하지 않는다.
            // 기기 하나에 설치할 APK는 -Pabi=arm64-v8a로 줄일 수 있다.
            abiFilters += providers.gradleProperty("abi").orNull?.split(",") ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }
    
    // CMake 설정
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    if (onDeviceSttDir != null) {
        sourceSets.getByName("main").assets.directories.add(onDeviceSttDir.path)
        // 압축하면 올릴 때마다 전체를 풀어야 한다.
        androidResources.noCompress += listOf("on-device-stt/encoder.onnx", "on-device-stt/decoder.onnx")
    }

    signingConfigs {
        if (releaseKeystoreFile.isNotBlank()) {
            create("release") {
                storeFile = rootProject.file(releaseKeystoreFile)
                storePassword = configValue("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = configValue("RELEASE_KEY_ALIAS")
                keyPassword = configValue("RELEASE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("roborazzi.test.record", "true")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    // 단위 테스트의 android.jar에는 org.json 구현이 없다.
    testImplementation(libs.json)
    // 화면 크기, 글자 크기, 다크모드 조합을 JVM에서 그려 본다.
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)

    // sherpa-onnx TTS (Espeak)
    implementation(files("libs/sherpa-onnx-1.12.24.aar"))
    implementation(libs.webrtc.android)
}

// 서버 주소가 빠졌거나 평문 주소라서 연결할 수 없는 배포용 APK가 만들어지지 않도록 막는다.
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val missing = missingConfigKeys
    val insecure = insecureConfigKeys
    doFirst {
        if (missing.isNotEmpty()) {
            throw GradleException("release 빌드에 필요한 설정 값이 없습니다: ${missing.joinToString()} (.env.example 참고)")
        }
        if (insecure.isNotEmpty()) {
            val details = insecure.entries.joinToString { (key, scheme) -> "$key($scheme)" }
            throw GradleException(
                "release 빌드는 평문 통신(http://, ws://)을 차단하므로 이 주소로는 연결할 수 없습니다. " +
                    "괄호 안의 형식으로 바꾸세요: $details. 평문 주소는 debug 빌드에서만 쓸 수 있습니다."
            )
        }
    }
}
