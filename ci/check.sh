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
  xcodebuild -project DawnLab.xcodeproj -scheme DawnLab -configuration Debug \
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
