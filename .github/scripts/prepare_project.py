from pathlib import Path
import re

project = Path("source/iOS/DuckDuckGo-iOS.xcodeproj/project.pbxproj")
text = project.read_text()
text = text.replace("knownRegions = (\n", 'knownRegions = (\n\t\t\t\t"zh-Hans",\n', 1)
text = re.sub(r"^.*9FADFC4A2F5FC56400CA16F7 /\\* DuckSansFont in Frameworks \\*/.*\\n", "", text, flags=re.M)
text = re.sub(r"^.*9FADFC492F5FC56400CA16F7 /\\* DuckSansFont \\*/.*\\n", "", text, flags=re.M)
text = re.sub(r"^.*9FADFC482F5FC56400CA16F7 /\\* XCRemoteSwiftPackageReference \\"native-apps-ducksans\\" \\*/.*\\n", "", text, flags=re.M)
text = re.sub(r"\\t\\t\\trepositoryURL = \\"git@github.com:duckduckgo/native-apps-ducksans.git\\";\\n\\t\\t\\trequirement = \\{.*?\\t\\t\\t\\};\\n\\t\\t\\};\\n", "", text, flags=re.S)
text = re.sub(r"\\t\\t\\tproductName = DuckSansFont;\\n\\t\\t};\\n", "", text)
if "native-apps-ducksans" in text or "DuckSansFont" in text:
    raise RuntimeError("Private font dependency remains")
project.write_text(text)
