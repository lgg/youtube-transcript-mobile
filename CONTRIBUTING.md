# Contributing

Use a feature branch and a pull request. Keep changes scoped, add regression fixtures for provider contracts, and run tests/lint once the code is ready using one explicit manual verification run on the dedicated self-hosted runner, after CI is enabled. No PR or push event starts CI. Use the existing runner tools and offline Gradle cache; do not install system tools. Download project dependencies only with the runner owner's explicit approval. Never add keys, signing material, captured credentials or private transcript examples.

Material 3 is the UI baseline: a single primary action, readable hierarchy, 48dp touch targets, adaptive width, system accessibility and light/dark colors. UI copy goes into Android string resources. Add new languages by adding `values-<locale>/strings.xml`, updating `res/xml/locales.xml` (the selector reads this configuration). Do not hardcode translated UI text in Kotlin.

Core parsing/request logic, storage, lifecycle state and Compose screens are separated. A new provider requires a provider entry, adapter/contract, settings and tests. The release gate reuses successful checks for an identical Git source tree, with a documented one-time compatibility allowance for the previously verified Android 1.0.0 source. Do not fabricate timestamps.

Release versions are independent by platform. Update `android/gradle.properties` and increment the integer version code for every Android release.
