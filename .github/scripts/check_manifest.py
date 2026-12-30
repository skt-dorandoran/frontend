"""release APK의 병합된 매니페스트에서 보안 설정을 확인한다. 사용법: check_manifest.py <AndroidManifest.xml>"""
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
# 다른 앱이 부를 수 있는 컴포넌트와 필요한 권한. 새로 공개할 때는 입력 검증을 확인하고 여기에 추가한다.
ALLOWED_EXPORTED = {
    "org.duckdns.dorandoran.callaiassistant.MainActivity": None,
    "org.duckdns.dorandoran.callaiassistant.AppInCallService": "android.permission.BIND_INCALL_SERVICE",
    "androidx.profileinstaller.ProfileInstallReceiver": "android.permission.DUMP",
}


def check(root):
    app = root.find("application")
    errors = []
    if app.get(ANDROID + "debuggable") == "true":
        errors.append("debuggable이 켜져 있습니다.")
    for name in ("allowBackup", "usesCleartextTraffic"):
        if app.get(ANDROID + name) != "false":
            errors.append(f"{name}이 false가 아닙니다.")
    exported = [c for c in app if c.get(ANDROID + "exported") == "true"]
    for component in exported:
        name, permission = component.get(ANDROID + "name"), component.get(ANDROID + "permission")
        if name not in ALLOWED_EXPORTED or ALLOWED_EXPORTED[name] != permission:
            errors.append(f"허용 목록과 다르게 공개된 컴포넌트입니다: {name} (권한 {permission})")
    print("exported:", *(f"{c.tag} {c.get(ANDROID + 'name')}" for c in exported), sep="\n  ")
    permissions = [p.get(ANDROID + "name") for p in root.iter("uses-permission")]
    print(f"uses-permission {len(permissions)}개:", *permissions, sep="\n  ")
    return errors


if __name__ == "__main__":
    problems = check(ET.parse(sys.argv[1]).getroot())
    for problem in problems:
        print(f"::error::{problem}")
    sys.exit(bool(problems))
