import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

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

// 휴대폰 안에서 받아쓰는 모델. GitHub에 일반 커밋으로 올릴 수 없는 크기라 이 저장소의 모델 릴리스에서 받는다.
// 모델을 바꿀 때는 새 태그로 릴리스를 만들고 주소와 해시를 함께 고친다. 릴리스의 파일은 바꾸지 않는다.
val onDeviceModelTag = "model-dysarthria-whisper-small-v1"
val onDeviceModelFiles = mapOf(
    "encoder.onnx" to "c49dc187b85742b84d4aadb0401f251a45210ce7a320134ca466a16cf6cc8d3d",
    "decoder.onnx" to "17f8d0b44a406ae6a5436a9d2629695af93ecf4217a788551f28c0ed9add610f",
    "tokens.txt" to "322362bc0c00621c42af0085c7d91b36b00ea9a2efbf05271e537922164cb1b6"
)

// 다른 모델을 시험할 때 쓰는 폴더(README 참고). 폴더 안에 on-device-stt/encoder.onnx, decoder.onnx, tokens.txt가 있어야 한다.
val onDeviceSttDir = providers.gradleProperty("onDeviceSttDir").orNull?.takeIf { it.isNotBlank() }?.let(::file)
if (onDeviceSttDir != null) {
    if (providers.environmentVariable("GITHUB_ACTIONS").isPresent) {
        throw GradleException("GitHub Actions에서는 모델 릴리스에 올린 모델만 쓸 수 있습니다.")
    }
    val expected = onDeviceModelFiles.keys.map { "on-device-stt/$it" }.toSet()
    val found = fileTree(onDeviceSttDir).files.map { it.relativeTo(onDeviceSttDir).invariantSeparatorsPath }.toSet()
    if (found != expected) {
        throw GradleException("onDeviceSttDir에는 다음 파일만 있어야 합니다: ${expected.joinToString()}")
    }
}

// -PonDeviceStt=false면 모델 없이 빌드한다.
val includeOnDeviceStt = onDeviceSttDir != null ||
    providers.gradleProperty("onDeviceStt").orNull?.toBooleanStrict() != false

// 음성 클론 모델. 받는 방법과 바꾸는 방법은 위와 같다.
val onDeviceVoiceTag = "model-voice-clone-ko-v1"
val onDeviceVoiceFiles = mapOf(
    "front.onnx" to "bf0963bb179f957efb3b38620ca137f1e1da95e465823504636090ebc7a9dc02",
    "decoder.onnx" to "b1f70eceb436e400af46ee734096efde1d5e8dcfa29397d69d12403a9b322a10",
    "convert.onnx" to "c9ec38fba9b317980d4bf2f1ac33301a5e3505ae15e577e4c5656d10ee860c35",
    "tone.onnx" to "8d49474807dab853fbec58d8e6b54fd547f261468a84777b60f67e2d3ee51ad0",
    "base_tone.bin" to "f1a25678f2fd860d22a0b3096ff57631695ebc6c1034cdb93abcca685a4b1e22",
    "symbols.txt" to "09525f598c8853ae932c0324062c149c9b1c0bc71604a0e8998dca64fdcb1156"
)

// -PonDeviceVoice=false면 음성 클론 모델 없이 빌드한다. 그러면 기본 목소리로만 읽는다.
val includeOnDeviceVoice = providers.gradleProperty("onDeviceVoice").orNull?.toBooleanStrict() != false

/** 모델 릴리스에서 파일을 받아 SHA-256을 확인하고 앱에 넣을 폴더로 복사한다. 이미 받은 파일은 다시 받지 않는다. */
@DisableCachingByDefault(because = "받은 파일을 Gradle 사용자 폴더에 따로 둔다")
abstract class FetchOnDeviceModel : DefaultTask() {
    /** 안내 문구에 쓰는 이름 */
    @get:Input
    abstract val label: Property<String>

    /** 이 모델을 빼고 빌드하는 Gradle 속성 */
    @get:Input
    abstract val skipProperty: Property<String>

    /** assets 안의 폴더 */
    @get:Input
    abstract val assetFolder: Property<String>

    @get:Input
    abstract val baseUrl: Property<String>

    /** 파일 이름과 SHA-256 */
    @get:Input
    abstract val sha256: MapProperty<String, String>

    @get:Internal
    abstract val downloadDir: DirectoryProperty

    @get:Internal
    abstract val offline: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val target = outputDir.get().dir(assetFolder.get()).asFile.apply { mkdirs() }
        sha256.get().forEach { (name, expected) ->
            val file = downloadDir.get().file(name).asFile
            if (!file.isFile || hash(file) != expected) download(name, expected, file)
            file.copyTo(target.resolve(name), overwrite = true)
        }
    }

    private fun download(name: String, expected: String, file: File) {
        val url = "${baseUrl.get()}/$name"
        val hint = "모델 없이 빌드하려면 -P${skipProperty.get()}=false를 붙이세요."
        if (offline.get()) {
            throw GradleException("${label.get()}을 아직 받지 않아 오프라인으로 빌드할 수 없습니다: $url\n$hint")
        }
        file.parentFile.mkdirs()
        // 받다가 끊긴 파일이 남거나 다른 빌드와 섞이지 않도록 확인한 뒤에 옮긴다.
        val part = File.createTempFile(name, ".part", file.parentFile)
        try {
            fetch(url, part, hint)
            val actual = hash(part)
            if (actual != expected) {
                throw GradleException("받은 모델 파일의 SHA-256이 다릅니다: $url\n  기대한 값 $expected\n  받은 값   $actual")
            }
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }

    private fun fetch(url: String, part: File, hint: String) {
        for (attempt in 1..ATTEMPTS) {
            try {
                logger.lifecycle("${label.get()}을 받습니다: $url")
                val connection = URI(url).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 30_000
                connection.readTimeout = 60_000
                try {
                    if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                    connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                } finally {
                    connection.disconnect()
                }
                return
            } catch (e: IOException) {
                if (attempt == ATTEMPTS) {
                    throw GradleException("${label.get()}을 받지 못했습니다. 네트워크를 확인하세요: $url ($e)\n$hint", e)
                }
                Thread.sleep(3_000L * attempt)
            }
        }
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val ATTEMPTS = 3
    }
}

fun fetchModelForEveryBuild(
    taskName: String, label: String, skipProperty: String, assetFolder: String, tag: String, files: Map<String, String>
) {
    val fetch = tasks.register<FetchOnDeviceModel>(taskName) {
        this.label = label
        this.skipProperty = skipProperty
        this.assetFolder = assetFolder
        baseUrl = "https://github.com/skt-dorandoran/frontend/releases/download/$tag"
        sha256 = files
        downloadDir = gradle.gradleUserHomeDir.resolve("tmate-models/$tag")
        offline = gradle.startParameter.isOffline
    }
    androidComponents.onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(fetch, FetchOnDeviceModel::outputDir)
    }
}

if (includeOnDeviceStt && onDeviceSttDir == null) {
    fetchModelForEveryBuild(
        "fetchOnDeviceModel", "기기 안 받아쓰기 모델", "onDeviceStt", "on-device-stt", onDeviceModelTag, onDeviceModelFiles
    )
}
if (includeOnDeviceVoice) {
    fetchModelForEveryBuild(
        "fetchOnDeviceVoice", "음성 클론 모델", "onDeviceVoice", "on-device-voice", onDeviceVoiceTag, onDeviceVoiceFiles
    )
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

        buildConfigField("boolean", "ON_DEVICE_STT", "$includeOnDeviceStt")
        buildConfigField("boolean", "ON_DEVICE_VOICE", "$includeOnDeviceVoice")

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
    }
    if (includeOnDeviceStt) {
        // 압축하면 올릴 때마다 전체를 풀어야 한다.
        androidResources.noCompress += listOf("on-device-stt/encoder.onnx", "on-device-stt/decoder.onnx")
    }

    // sherpa-onnx와 ONNX Runtime이 같은 버전(1.17.1)의 라이브러리를 함께 담고 있다.
    packaging.jniLibs.pickFirsts += "**/libonnxruntime.so"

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
    // 음성 클론. 버전은 sherpa-onnx에 든 ONNX Runtime과 같아야 한다.
    implementation(libs.onnxruntime.android)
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
