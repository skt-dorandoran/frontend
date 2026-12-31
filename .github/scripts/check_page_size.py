"""APK의 64비트 네이티브 라이브러리가 16KB 페이지 기기에서 열리는지 확인한다. 사용법: check_page_size.py <APK>"""
import struct
import sys
import zipfile

PAGE = 16 * 1024
PT_LOAD = 1

failed = False
with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in sorted(n for n in apk.namelist() if n.startswith(("lib/arm64-v8a/", "lib/x86_64/"))):
        data = apk.read(name)
        offset, = struct.unpack_from("<Q", data, 32)
        size, count = struct.unpack_from("<HH", data, 54)
        headers = [struct.unpack_from("<IIQQQQQQ", data, offset + i * size) for i in range(count)]
        align = min(h[7] for h in headers if h[0] == PT_LOAD)
        ok = align >= PAGE and align % PAGE == 0
        failed |= not ok
        print("PASS" if ok else "FAIL", hex(align), name)
sys.exit(failed)
