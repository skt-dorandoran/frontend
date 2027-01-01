// voiceclone/OnnxModel.kt의 네이티브 구현. sherpa-onnx에 든 libonnxruntime.so를 함께 쓴다.
#include <dlfcn.h>
#include <jni.h>

#include <string>
#include <vector>

#include "onnxruntime/onnxruntime_c_api.h"

namespace {

const OrtApi* g_api = nullptr;
OrtEnv* g_env = nullptr;
std::string g_load_error;

void Throw(JNIEnv* env, const char* message) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type != nullptr) env->ThrowNew(type, message);
}

// 오류가 있으면 Java 예외를 던지고 false
bool Ok(JNIEnv* env, OrtStatus* status) {
    if (status == nullptr) return true;
    Throw(env, g_api->GetErrorMessage(status));
    g_api->ReleaseStatus(status);
    return false;
}

bool Load(JNIEnv* env) {
    // 정적 지역 변수의 초기화는 여러 스레드에서 불러도 한 번만 실행된다.
    static const bool loaded = [] {
        void* library = dlopen("libonnxruntime.so", RTLD_NOW);
        if (library == nullptr) {
            g_load_error = "cannot open libonnxruntime.so";
            return false;
        }
        auto base = reinterpret_cast<const OrtApiBase* (*)()>(dlsym(library, "OrtGetApiBase"));
        g_api = base != nullptr ? base()->GetApi(ORT_API_VERSION) : nullptr;
        if (g_api == nullptr) {
            g_load_error = "unsupported libonnxruntime.so";
            return false;
        }
        if (OrtStatus* status = g_api->CreateEnv(ORT_LOGGING_LEVEL_WARNING, "voice", &g_env)) {
            g_load_error = g_api->GetErrorMessage(status);
            g_api->ReleaseStatus(status);
            return false;
        }
        return true;
    }();
    if (!loaded) Throw(env, g_load_error.c_str());
    return loaded;
}

struct Model {
    OrtSession* session = nullptr;
    OrtMemoryInfo* memory = nullptr;
    std::string output;

    ~Model() {
        if (session != nullptr) g_api->ReleaseSession(session);
        if (memory != nullptr) g_api->ReleaseMemoryInfo(memory);
    }
};

// 실행이 끝날 때까지 Java 배열의 복사본과 텐서를 잡아 둔다.
struct Inputs {
    std::vector<std::string> names;
    std::vector<std::vector<float>> floats;
    std::vector<std::vector<int64_t>> longs;
    std::vector<std::vector<int64_t>> shapes;
    std::vector<OrtValue*> values;

    ~Inputs() {
        for (OrtValue* value : values) g_api->ReleaseValue(value);
    }
};

std::vector<int64_t> ToVector(JNIEnv* env, jlongArray array) {
    std::vector<int64_t> out(env->GetArrayLength(array));
    env->GetLongArrayRegion(array, 0, static_cast<jsize>(out.size()), reinterpret_cast<jlong*>(out.data()));
    return out;
}

bool Configure(JNIEnv* env, OrtSessionOptions* options, int threads) {
    // 문장마다 길이가 달라 메모리를 잡아 두면 계속 늘어난다.
    return Ok(env, g_api->SetIntraOpNumThreads(options, threads)) &&
           Ok(env, g_api->DisableCpuMemArena(options)) &&
           Ok(env, g_api->DisableMemPattern(options));
}

bool Open(JNIEnv* env, Model* model, const char* path, OrtSessionOptions* options) {
    if (!Ok(env, g_api->CreateSession(g_env, path, options, &model->session))) return false;
    if (!Ok(env, g_api->CreateCpuMemoryInfo(OrtDeviceAllocator, OrtMemTypeDefault, &model->memory))) return false;
    OrtAllocator* allocator = nullptr;
    char* name = nullptr;
    if (!Ok(env, g_api->GetAllocatorWithDefaultOptions(&allocator))) return false;
    if (!Ok(env, g_api->SessionGetOutputName(model->session, 0, allocator, &name))) return false;
    model->output = name;
    return Ok(env, g_api->AllocatorFree(allocator, name));
}

jfloatArray ToArray(JNIEnv* env, OrtValue* value) {
    OrtTensorTypeAndShapeInfo* info = nullptr;
    size_t count = 0;
    float* data = nullptr;
    if (!Ok(env, g_api->GetTensorTypeAndShape(value, &info))) return nullptr;
    const bool counted = Ok(env, g_api->GetTensorShapeElementCount(info, &count));
    g_api->ReleaseTensorTypeAndShapeInfo(info);
    if (!counted || !Ok(env, g_api->GetTensorMutableData(value, reinterpret_cast<void**>(&data)))) return nullptr;
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(count));
    if (out != nullptr) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(count), data);
    return out;
}

}  // namespace

#define JNI(type, name) \
    extern "C" JNIEXPORT type JNICALL Java_org_duckdns_dorandoran_callaiassistant_voiceclone_##name

JNI(jlong, OnnxModel_nativeOpen)(JNIEnv* env, jclass, jstring path, jint threads) {
    if (!Load(env)) return 0;
    OrtSessionOptions* options = nullptr;
    if (!Ok(env, g_api->CreateSessionOptions(&options))) return 0;
    auto* model = new Model();
    const char* file = env->GetStringUTFChars(path, nullptr);
    const bool opened = file != nullptr && Configure(env, options, threads) && Open(env, model, file, options);
    if (file != nullptr) env->ReleaseStringUTFChars(path, file);
    g_api->ReleaseSessionOptions(options);
    if (opened) return reinterpret_cast<jlong>(model);
    delete model;
    return 0;
}

JNI(void, OnnxModel_nativeClose)(JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Model*>(handle);
}

JNI(jfloatArray, OnnxModel_nativeRun)
(JNIEnv* env, jclass, jlong handle, jlong stop, jobjectArray names, jobjectArray data, jobjectArray shapes) {
    auto* model = reinterpret_cast<Model*>(handle);
    const jsize count = env->GetArrayLength(names);
    jclass float_array = env->FindClass("[F");
    Inputs in;
    // 텐서가 안쪽 벡터의 주소를 가리키므로 옮겨지지 않게 미리 잡아 둔다.
    in.floats.reserve(count);
    in.longs.reserve(count);
    in.shapes.reserve(count);
    for (jsize i = 0; i < count; i++) {
        auto name = static_cast<jstring>(env->GetObjectArrayElement(names, i));
        const char* text = env->GetStringUTFChars(name, nullptr);
        if (text == nullptr) return nullptr;
        in.names.emplace_back(text);
        env->ReleaseStringUTFChars(name, text);

        auto shape = static_cast<jlongArray>(env->GetObjectArrayElement(shapes, i));
        in.shapes.push_back(ToVector(env, shape));
        jobject array = env->GetObjectArrayElement(data, i);
        void* bytes;
        size_t size;
        ONNXTensorElementDataType type;
        if (env->IsInstanceOf(array, float_array)) {
            auto source = static_cast<jfloatArray>(array);
            in.floats.emplace_back(env->GetArrayLength(source));
            env->GetFloatArrayRegion(source, 0, static_cast<jsize>(in.floats.back().size()), in.floats.back().data());
            bytes = in.floats.back().data();
            size = in.floats.back().size() * sizeof(float);
            type = ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT;
        } else {
            in.longs.push_back(ToVector(env, static_cast<jlongArray>(array)));
            bytes = in.longs.back().data();
            size = in.longs.back().size() * sizeof(int64_t);
            type = ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64;
        }
        env->DeleteLocalRef(array);
        env->DeleteLocalRef(shape);
        env->DeleteLocalRef(name);
        OrtValue* value = nullptr;
        if (!Ok(env, g_api->CreateTensorWithDataAsOrtValue(model->memory, bytes, size, in.shapes.back().data(),
                                                           in.shapes.back().size(), type, &value))) {
            return nullptr;
        }
        in.values.push_back(value);
    }

    std::vector<const char*> input_names;
    for (const std::string& name : in.names) input_names.push_back(name.c_str());
    const char* output_name = model->output.c_str();
    OrtValue* output = nullptr;
    if (!Ok(env, g_api->Run(model->session, reinterpret_cast<OrtRunOptions*>(stop), input_names.data(),
                            in.values.data(), in.values.size(), &output_name, 1, &output))) {
        return nullptr;
    }
    jfloatArray result = ToArray(env, output);
    g_api->ReleaseValue(output);
    return result;
}

JNI(jlong, OnnxStop_nativeCreate)(JNIEnv* env, jclass) {
    OrtRunOptions* options = nullptr;
    if (!Load(env) || !Ok(env, g_api->CreateRunOptions(&options))) return 0;
    return reinterpret_cast<jlong>(options);
}

JNI(void, OnnxStop_nativeStop)(JNIEnv* env, jclass, jlong handle) {
    Ok(env, g_api->RunOptionsSetTerminate(reinterpret_cast<OrtRunOptions*>(handle)));
}

JNI(void, OnnxStop_nativeClose)(JNIEnv*, jclass, jlong handle) {
    g_api->ReleaseRunOptions(reinterpret_cast<OrtRunOptions*>(handle));
}
