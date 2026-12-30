#!/bin/bash
# 패치에 들어 있는 믹서 소스를 꺼내 호스트에서 테스트한다. clang++ 또는 g++ 필요.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
(cd "$work" && git init -q && git apply --include='modules/audio_device/tts_mic_mixer.*' "$here/../webrtc-custom.patch")
# 기존 구현과 비트 단위로 비교하므로 FMA 축약은 끈다.
for sanitizer in address,undefined thread; do
  echo "[$sanitizer]"
  "${CXX:-c++}" -std=c++20 -O1 -g -ffp-contract=off -Wall -Wextra -Werror "-fsanitize=$sanitizer" -fno-sanitize-recover=all \
    -I"$work" "$work/modules/audio_device/tts_mic_mixer.cc" "$here/tts_mic_mixer_test.cc" -pthread -o "$work/test"
  "$work/test"
done
