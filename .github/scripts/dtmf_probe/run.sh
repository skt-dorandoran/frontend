#!/usr/bin/env bash
# DtmfLoopbackTest를 여러 번 돌리며 기기 안의 RTP 패킷과 로그를 남긴다. 사용법: run.sh <횟수> <부하 프로세스 수>
set -u
mkdir -p result
adb root; adb wait-for-device; sleep 5
adb install -r apk/debug/app-debug.apk; adb install -r apk/androidTest/debug/app-debug-androidTest.apk
adb shell which tcpdump
adb logcat -G 16M
for _ in $(seq "$2"); do (while :; do :; done) & done
for i in $(seq "$1"); do
  adb logcat -c
  adb shell "tcpdump -i lo -s 64 -w /data/local/tmp/r.pcap udp" > /dev/null 2>&1 &
  sleep 1
  adb shell am instrument -w -e class org.duckdns.dorandoran.callaiassistant.DtmfLoopbackTest \
    org.duckdns.dorandoran.callaiassistant.test/androidx.test.runner.AndroidJUnitRunner | grep -E '^OK|Failures:|Expected|expected' | sort -u | tr '\n' ' '
  echo "round $i"
  adb shell pkill -INT tcpdump; sleep 1
  adb pull /data/local/tmp/r.pcap "result/$i.pcap" > /dev/null
  adb logcat -d -v epoch -v printable 'DtmfLoopbackTest:*' 'org.webrtc.Logging:*' 'TestRunner:*' '*:S' > "result/$i.log"
done
kill $(jobs -p) 2> /dev/null
exit 0
