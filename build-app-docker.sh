#!/bin/bash
# Docker 안에서 앱을 빌드한다. 인자로 Gradle 작업을 넘길 수 있다.
# 예) ./build-app-docker.sh testDebugUnitTest assembleDebug
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
IMAGE=tmate-android-builder

if [ $# -eq 0 ]; then
  set -- assembleDebug
fi

docker build --platform linux/amd64 -t "$IMAGE" - < "$ROOT_DIR/Dockerfile.android"

RUN_ARGS=(
  --rm
  --platform linux/amd64
  -v "$ROOT_DIR:/workspace"
  -v tmate-gradle-home:/opt/gradle-home
  # 호스트에서 만든 네이티브 빌드 캐시와 섞이지 않게 한다.
  -v /workspace/app/.cxx
)
# 호스트의 sdk.dir 경로는 컨테이너에 없으므로 가린다.
if [ -f "$ROOT_DIR/local.properties" ]; then
  RUN_ARGS+=(-v /dev/null:/workspace/local.properties:ro)
fi

docker run "${RUN_ARGS[@]}" "$IMAGE" ./gradlew --no-daemon "$@"
