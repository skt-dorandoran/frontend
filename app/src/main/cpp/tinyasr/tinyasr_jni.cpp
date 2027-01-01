// 통화 자막용 음성 인식(tinyasr)을 부르는 JNI. 모델과 세션은 스레드 하나(stt/LiveCaptions.kt)에서만 쓴다.
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <time.h>

#include <cstring>

#include "tinyasr.h"

// stt/TinyAsr.kt의 LEAD_SEC와 같아야 한다.
constexpr int kLeadSamples = 19200;

namespace {

jbyteArray ToBytes(JNIEnv *env, const char *json) {
    if (json == nullptr) return nullptr;
    const auto size = static_cast<jsize>(strlen(json));
    jbyteArray bytes = env->NewByteArray(size);
    if (bytes != nullptr) env->SetByteArrayRegion(bytes, 0, size, reinterpret_cast<const jbyte *>(json));
    return bytes;
}

bool g_pretend_slow = false;
double g_skew = 0;

// 시계를 주면 인식에 걸린 시간을 보고 다시 인식하는 간격을 스스로 늘린다.
double Now() {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    if (g_pretend_slow) g_skew += 1;
    return static_cast<double>(now.tv_sec) + static_cast<double>(now.tv_nsec) * 1e-9 + g_skew;
}

void Throw(JNIEnv *env, const char *message) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}

class Asset {
public:
    Asset(AAssetManager *manager, const char *path) : asset_(AAssetManager_open(manager, path, AASSET_MODE_BUFFER)) {}
    ~Asset() { if (asset_ != nullptr) AAsset_close(asset_); }
    Asset(const Asset &) = delete;
    Asset &operator=(const Asset &) = delete;

    const uint8_t *data() const {
        return asset_ == nullptr ? nullptr : static_cast<const uint8_t *>(AAsset_getBuffer(asset_));
    }
    size_t size() const { return asset_ == nullptr ? 0 : static_cast<size_t>(AAsset_getLength64(asset_)); }

private:
    AAsset *asset_;
};

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_load(
        JNIEnv *env, jobject, jobject assets, jstring model_path, jstring vad_path) {
    AAssetManager *manager = AAssetManager_fromJava(env, assets);
    const char *model_name = env->GetStringUTFChars(model_path, nullptr);
    const char *vad_name = env->GetStringUTFChars(vad_path, nullptr);
    char error[256] = "model files missing";
    tinyasr_models *models = nullptr;
    {
        Asset model(manager, model_name);
        Asset vad(manager, vad_name);
        if (model.data() != nullptr && vad.data() != nullptr) {
            models = tinyasr_load(model.data(), model.size(), vad.data(), vad.size(), error, sizeof error);
        }
    }
    env->ReleaseStringUTFChars(model_path, model_name);
    env->ReleaseStringUTFChars(vad_path, vad_name);
    if (models == nullptr) Throw(env, error);
    return reinterpret_cast<jlong>(models);
}

JNIEXPORT void JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_free(JNIEnv *, jobject, jlong models) {
    tinyasr_free(reinterpret_cast<tinyasr_models *>(models));
}

JNIEXPORT jlong JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_openSession(JNIEnv *env, jobject, jlong models) {
    char error[256] = "session failed";
    // 다시 인식하는 횟수를 줄이는 low_cpu로 두 사람의 말을 스레드 하나에서 처리한다.
    tinyasr_session *session = tinyasr_session_new(
            reinterpret_cast<tinyasr_models *>(models), "ko", Now, 0, 1, error, sizeof error);
    if (session == nullptr) {
        Throw(env, error);
        return 0;
    }
    // tinyasr는 말하는 중에 쓰는 가벼운 인식과 문장 전체를 다시 듣는 인식을 함께 돌리는데, 앞의 것이 계산의 절반 넘게 차지한다.
    // 느린 기기라고 판단하면 앞의 것을 끄므로, 무음을 조금 넣는 동안 시계를 빨리 돌려 처음부터 끄게 한다. 확정 문장의 정확도는 그대로다.
    static const float lead[kLeadSamples] = {};
    g_pretend_slow = true;
    tinyasr_session_push(session, lead, kLeadSamples);
    g_pretend_slow = false;
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jbyteArray JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_push(
        JNIEnv *env, jobject, jlong session, jfloatArray pcm, jint size) {
    jfloat *samples = env->GetFloatArrayElements(pcm, nullptr);
    if (samples == nullptr) return nullptr;
    const char *events = tinyasr_session_push(
            reinterpret_cast<tinyasr_session *>(session), samples, static_cast<size_t>(size));
    env->ReleaseFloatArrayElements(pcm, samples, JNI_ABORT);
    return ToBytes(env, events);
}

JNIEXPORT jbyteArray JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_finish(JNIEnv *env, jobject, jlong session) {
    return ToBytes(env, tinyasr_session_finish(reinterpret_cast<tinyasr_session *>(session)));
}

JNIEXPORT void JNICALL
Java_org_duckdns_dorandoran_callaiassistant_stt_TinyAsr_closeSession(JNIEnv *, jobject, jlong session) {
    tinyasr_session_free(reinterpret_cast<tinyasr_session *>(session));
}

}  // extern "C"
