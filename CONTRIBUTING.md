# Contributing

Use a feature branch and a pull request. Finish the implementation and regression tests before opening the PR. GitHub-hosted CI checks changed platform inputs only. The same build/test input fingerprint reuses a retained verified artifact across branches, merges and unrelated documentation changes. CI configuration changes run lightweight policy checks, not application builds. Never commit signing material, keys, credentials or private transcript examples.

Material 3 is the UI baseline: a single primary action, readable hierarchy, 48dp touch targets, adaptive width, system accessibility and light/dark colors. UI copy goes into Android string resources. Add new languages by adding `values-<locale>/strings.xml`, updating `res/xml/locales.xml` (the selector reads this configuration). Do not hardcode translated UI text in Kotlin.

Core parsing/request logic, storage, lifecycle state and Compose screens are separated. A new provider requires a provider entry, adapter/contract, settings and tests. Release jobs consume verified artifacts; Android signs the existing unsigned APK and iOS publishes the existing IPA. See [CI and releases](docs/releases.md). Do not fabricate timestamps.

Release versions are independent by platform. Update `android/gradle.properties` and increment the integer version code for every Android release.

Android and iOS releases are always stable by default. Use exact `android-vX.Y.Z` / `ios-vX.Y.Z` tags and no prerelease flags. Additional manual device acceptance belongs in #32; it is not a separate release channel. Do not change installed app identifiers to alter historical internal naming. Version metadata is a real build input; verify each changed platform once and reuse its artifact for publication.
