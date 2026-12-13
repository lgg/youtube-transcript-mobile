#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
swift test --package-path ios
sdk="$(xcrun --sdk iphoneos --show-sdk-path)"
sdk_version="$(xcrun --sdk iphoneos --show-sdk-version)"
app="$PWD/dist/Payload/YouTubeTranscript.app"
mkdir -p "$app"
cp ios/App/Info.plist "$app/Info.plist"
cp -R ios/App/ru.lproj "$app/"
cp ios/App/ThirdPartyNotices.txt "$app/"
/usr/libexec/PlistBuddy -c "Add :DTPlatformName string iphoneos" "$app/Info.plist"
/usr/libexec/PlistBuddy -c "Add :DTSDKName string iphoneos$sdk_version" "$app/Info.plist"
xcrun --sdk iphoneos swiftc -swift-version 5 -parse-as-library -O -target arm64-apple-ios16.0 -sdk "$sdk" -module-name YouTubeTranscript ios/Core/Transcript.swift ios/App/Main.swift -o "$app/YouTubeTranscript"
swift ios/App/MakeIcons.swift "$app"
plutil -lint "$app/Info.plist"
test "$(lipo -archs "$app/YouTubeTranscript")" = arm64
xcrun vtool -show-build "$app/YouTubeTranscript"
file "$app/YouTubeTranscript"
# An ad-hoc signature is deliberately replaced by AltStore's personal signing.
codesign --force --sign - "$app"
codesign --verify --strict "$app"
version=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$app/Info.plist")
cd dist
name="YouTubeTranscript-iOS-$version.ipa"
zip -qry "$name" Payload
unzip -t "$name"
unzip -Z1 "$name" | grep -Fx 'Payload/YouTubeTranscript.app/YouTubeTranscript'
shasum -a 256 "$name" > "$name.sha256"
