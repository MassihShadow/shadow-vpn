#!/usr/bin/env python3
"""Apply Shadow branding to the checked-out v2rayNG source (tag 2.3.15).

Changes:
 1. app_name  -> Shadow
 2. applicationId -> com.shadow.vpn, versionName 1.0.0, versionCode 1
 3. ndkVersion pinned to 30.0.16248370 (same as CI)
 4. APK output file name v2rayNG_<ver>_<abi>.apk -> Shadow_<ver>_<abi>.apk
 5. Launcher icons replaced with the Shadow icon set (patch/icons)
"""
import re
import shutil
import pathlib

HERE = pathlib.Path(__file__).resolve().parent      # <repo>/patch
ROOT = HERE.parent                                  # repo root
VNG = ROOT / "v2rayng"
APP = VNG / "V2rayNG" / "app"
RES = APP / "src" / "main" / "res"

# ---- 1) app name + user-visible strings --------------------------------
sp = RES / "values" / "strings.xml"
s = sp.read_text(encoding="utf-8")
s2 = re.sub(r'(<string name="app_name"[^>]*>)[^<]*(</string>)',
            r'\g<1>Shadow\g<2>', s, count=1)
assert s2 != s, "app_name not patched (pattern mismatch)"
s2 = s2.replace('<string name="notification_channel_service">v2rayNG service</string>',
                '<string name="notification_channel_service">Shadow service</string>')
sp.write_text(s2, encoding="utf-8")

# ---- 2) gradle: id / version / ndk / output names ----------------------
g = APP / "build.gradle.kts"
s = g.read_text(encoding="utf-8")
assert 'applicationId = "com.v2ray.ang"' in s, "applicationId pattern missing"
s = s.replace('applicationId = "com.v2ray.ang"',
              'applicationId = "com.shadow.vpn"')
s = re.sub(r'versionCode = \d+', 'versionCode = 1', s, count=1)
s = re.sub(r'versionName = "[^"]*"', 'versionName = "1.0.0"', s, count=1)
if "ndkVersion" not in s:
    s = s.replace("android {",
                  'android {\n    ndkVersion = "30.0.16248370"', 1)
s = s.replace('v2rayNG_${variant.versionName}_${abi}.apk',
              'Shadow_${variant.versionName}_${abi}.apk')
g.write_text(s, encoding="utf-8")

# ---- 3) icons -----------------------------------------------------------
icons = HERE / "icons"
count = 0
for src in list(icons.rglob("*.png")) + list((icons / "mipmap-anydpi-v26").glob("*.xml")):
    rel = src.relative_to(icons)
    dst = RES / rel
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    count += 1

print(f"patched: app_name=Shadow, appId=com.shadow.vpn, version=1.0.0, icons={count}")
