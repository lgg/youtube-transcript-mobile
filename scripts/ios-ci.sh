#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
swift test --package-path ios
mkdir -p dist/Payload
python3 ios/App/make-project.py dist/YouTubeTranscript.xcodeproj
xcodebuild -project dist/YouTubeTranscript.xcodeproj -target YouTubeTranscript -configuration Release -sdk iphoneos \
  CONFIGURATION_BUILD_DIR="$PWD/dist/Build" CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO build
app="$PWD/dist/Payload/YouTubeTranscript.app"
cp -R dist/Build/YouTubeTranscript.app "$app"
swift ios/App/MakeIcons.swift "$app"
plutil -lint "$app/Info.plist"
extension="$app/PlugIns/TranscriptShare.appex"
test -d "$extension"
plutil -lint "$extension/Info.plist"
test "$(lipo -archs "$app/YouTubeTranscript")" = arm64
test "$(lipo -archs "$extension/TranscriptShare")" = arm64
metadata=$(find "$app" -type d -iname 'Metadata.appintents' -print -quit)
test -n "$metadata"
test -n "$(find "$metadata" -type f -size +0c -print -quit)"
xcrun vtool -show-build "$app/YouTubeTranscript"
# An ad-hoc signature is deliberately replaced by the selected personal signer.
# Default stable IPA requires no new provisioning capability. Signers which support
# app groups can opt in to the matching entitlement for both targets.
if [[ "${YT_TRANSCRIPT_ENABLE_APP_GROUP:-0}" == 1 ]]; then
  codesign --force --sign - --entitlements ios/App/HistorySharing.entitlements "$extension"
  codesign --force --sign - --entitlements ios/App/HistorySharing.entitlements "$app"
else
  codesign --force --sign - "$extension"
  codesign --force --sign - "$app"
fi
codesign --verify --strict "$extension"
codesign --verify --strict "$app"
version=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$app/Info.plist")
test "$version" = "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$extension/Info.plist")"
cd dist
name="YouTubeTranscript-iOS-$version.ipa"
zip -qry "$name" Payload
unzip -t "$name"
unzip -Z1 "$name" | grep -Fx 'Payload/YouTubeTranscript.app/YouTubeTranscript'
unzip -Z1 "$name" | grep -Fx 'Payload/YouTubeTranscript.app/PlugIns/TranscriptShare.appex/TranscriptShare'
python3 ../scripts/verify-mobile-metadata.py ios "$name"
shasum -a 256 "$name" > "$name.sha256"
