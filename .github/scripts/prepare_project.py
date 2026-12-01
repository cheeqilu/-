from pathlib import Path
import re

project = Path("source/iOS/DuckDuckGo-iOS.xcodeproj/project.pbxproj")
text = project.read_text()
text = text.replace("knownRegions = (\n", 'knownRegions = (\n\t\t\t\t"zh-Hans",\n', 1)

font_ids = [
    "9FADFC4A2F5FC56400CA16F7",
    "9FADFC492F5FC56400CA16F7",
    "9FADFC482F5FC56400CA16F7",
]
for ident in font_ids[1:]:
    text = re.sub(r"^\t\t" + ident + r" .*?^\t\t};\n", "", text, flags=re.M | re.S)
text = "".join(
    line for line in text.splitlines(keepends=True)
    if not any(ident in line for ident in font_ids)
)
if "native-apps-ducksans" in text:
    raise RuntimeError("Private font dependency remains")
if text.count("${EXPANDED_CODE_SIGN_IDENTITY}") != 1:
    raise RuntimeError("Expected GRDB signing script not found")
text = text.replace("${EXPANDED_CODE_SIGN_IDENTITY}", "${EXPANDED_CODE_SIGN_IDENTITY:--}")
project.write_text(text)

resolved = Path("source/iOS/DuckDuckGo-iOS.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved")
if resolved.exists():
    resolved.unlink()
