cmake_minimum_required(VERSION 3.22.1)

project("audio_mixer")

# C++17 표준 사용
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# 소스 파일
add_library(audio_mixer SHARED
    audio_mixer_jni.cpp
    audio_mixer.cpp
    tts_pcm_queue.cpp
)

# Android 로그 라이브러리 링크
find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(audio_mixer
    ${log-lib}
    ${android-lib}
)

# 통화 자막용 음성 인식. 미리 빌드한 라이브러리이며 만드는 방법은 tinyasr/build.sh에 있다.
add_library(tinyasr SHARED IMPORTED)
set_target_properties(tinyasr PROPERTIES
    IMPORTED_LOCATION ${CMAKE_SOURCE_DIR}/tinyasr/lib/${ANDROID_ABI}/libtinyasr.so)
add_library(tinyasr_jni SHARED tinyasr/tinyasr_jni.cpp)
target_link_libraries(tinyasr_jni tinyasr ${android-lib})

# 음성 클론 모델 실행. libonnxruntime.so는 실행할 때 연다.
add_library(onnx_model SHARED onnx_model_jni.cpp)
target_link_libraries(onnx_model dl)
