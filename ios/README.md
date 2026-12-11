# iOS preview

Native SwiftUI app for iOS 16+ on arm64 devices. Foundation-based provider contracts, local history, Keychain credentials, configurable fallback, text and timed results, TXT export, system/light/dark appearance and initial English/Russian localization.

Build and test on a standard GitHub-hosted macOS runner. Locally with Xcode: `bash scripts/ios-ci.sh` from the repository root. The generated IPA is ad-hoc signed only, with no Apple distribution certificate, provisioning profile or privileged entitlements. AltStore Classic / SideStore must re-sign it using your own Apple account.

Install: download the IPA from the iOS **pre-release** in GitHub Releases, save it in Files, open AltStore Classic > My Apps > +, choose the IPA and follow the signing prompts. Enable Developer Mode if required. Refresh through your sideloading tool before the personal provisioning profile expires. AltStore PAL is not the arbitrary-IPA installer. Do not remove the previous installation when updating if you wish to preserve its local data.

Preview limitations: physical iPhone installation, live provider behavior, full localization and feature parity have not been accepted yet. This initial build does not include an iOS Share Extension, named fallback profiles, widgets, provider-specific cooldowns or streaming response bounds. Use copy/paste from YouTube instead of direct share. Provider endpoints are the same as the Android implementation; availability is not guaranteed. Issue #21 remains open. Android releases remain stable and retain their existing signature.
