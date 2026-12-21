#!/bin/bash
set -euo pipefail
mkdir -p evidence
tmp=$(mktemp -d)
if [ -n "${GITHUB_ACTIONS:-}" ]; then
  export DEVELOPER_DIR=$(python3 - <<'PY'
import glob,re
paths=glob.glob('/Applications/Xcode_26*.app')
stable=[p for p in paths if re.search(r'Xcode_26(\.\d+)*\.app$',p)]
print(max(stable,key=lambda p:tuple(map(int,re.findall(r'\d+',p)))) + '/Contents/Developer' if stable else '/Applications/Xcode.app/Contents/Developer')
PY
)
fi
xcodebuild -version | tee evidence/version.txt
plutil -lint DawnLab/Info.plist
cat DawnLab/Trial.swift Tests/TrialChecks.swift > "$tmp/main.swift"
xcrun swift "$tmp/main.swift" | tee evidence/gates.txt
build() {
  local config=Debug
  if [ "$2" = device ]; then config=Release; fi
  xcodebuild -project DawnLab.xcodeproj -scheme DawnLab -configuration "$config" \
    -destination "generic/platform=$1" -derivedDataPath "$tmp/Build" -jobs 3 \
    CODE_SIGNING_ALLOWED=NO COMPILATION_CACHE_ENABLE_CACHING=NO build \
    2>&1 | tee "evidence/$2.log" | grep -E 'error:|warning:|BUILD |AppIntents' || {
      tail -40 "evidence/$2.log"
      return 1
    }
}
build "iOS Simulator" sim
app="$tmp/Build/Build/Products/Debug-iphonesimulator/DawnLab.app"
test -s "$app/Demo/tone.m4a"
test -d "$app/Metadata.appintents"
xcrun simctl list devices available -j > "$tmp/devices.json"
device=$(python3 - "$tmp/devices.json" <<'PY'
import json,sys
options=[(tuple(map(int,key.split('iOS-')[1].split('-'))), item['name'], item['udid'])
    for key,devices in json.load(open(sys.argv[1]))['devices'].items() if 'iOS-' in key
    for item in devices if item['name'].startswith('iPhone') and item['isAvailable']]
candidates=[o for o in options if o[0]>=(26,)]
assert candidates, "No compatible iPhone simulator installed"
print(max(candidates)[2])
PY
)
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" "$app"
bundle=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Info.plist")
xcrun simctl launch "$device" "$bundle" -DawnLabSmoke
data=$(xcrun simctl get_app_container "$device" "$bundle" data)
for tick in {1..30}; do
  if [ -s "$data/Documents/smoke.txt" ]; then break; fi
  sleep 1
done
xcrun simctl io "$device" screenshot evidence/simulator.png
if [ ! -s "$data/Documents/smoke.txt" ]; then
  xcrun simctl spawn "$device" log show --last 1m --predicate 'process == "DawnLab"' | tail -60 || true
  exit 1
fi
cp "$data/Documents/smoke.txt" evidence/
cat evidence/smoke.txt
grep -q '^PASS' evidence/smoke.txt
build iOS device

# Deliver only the physical iOS application for local development signing.
release="$tmp/Build/Build/Products/Release-iphoneos/DawnLab.app"
test -x "$release/DawnLab"
test -d "$release/Metadata.appintents"
test -s "$release/Demo/tone.m4a"
test ! -f "$release/embedded.mobileprovision"
xcrun lipo "$release/DawnLab" -verify_arch arm64
xcrun vtool -show-build "$release/DawnLab" | tee evidence/platform.txt
grep -Eiq 'platform[[:space:]]+ios[[:space:]]*$' evidence/platform.txt
grep -Eq 'minos[[:space:]]+16\.0(\.0)?[[:space:]]*$' evidence/platform.txt
mkdir -p "$tmp/package/Payload" dist
ditto "$release" "$tmp/package/Payload/DawnLab.app"
ipa="$PWD/dist/DawnLab-0.2-unsigned.ipa"
(cd "$tmp/package" && /usr/bin/zip -qry -X "$ipa" Payload)
python3 - "$ipa" <<'PY'
import plistlib,sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    app='Payload/DawnLab.app/'
    assert all(n == 'Payload/' or n.startswith(app) for n in z.namelist())
    info=plistlib.loads(z.read(app+'Info.plist'))
    assert info['CFBundleIdentifier']=='com.cheeqilu.dawnlab'
    assert info['CFBundleSupportedPlatforms']==['iPhoneOS']
    assert info['MinimumOSVersion']=='16.0' and info['CFBundleShortVersionString']=='0.2'
    assert z.getinfo(app+info['CFBundleExecutable']).external_attr >> 16 & 0o111
    assert not any(n.endswith('.mobileprovision') for n in z.namelist())
    print('PASS device IPA', info['CFBundleIdentifier'], info['MinimumOSVersion'], len(z.namelist()),'entries')
PY
(cd dist && shasum -a 256 *.ipa | tee ../evidence/sha256.txt)
