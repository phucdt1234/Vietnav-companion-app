# Third-Party Notices & Licensing

## VietNav Companion Source Code

Copyright (c) 2026 Truong Phuc (`phucdt1234`)

Original source code in this repository is licensed under the MIT License. See [LICENSE](LICENSE) for the full license text.

The MIT License applies only to the original VietNav Companion source files and does not extend to third-party binary SDKs or dependencies listed below.

---

## Bundled Proprietary Components

### Xiaomi XMS Wearable SDK

- Artifact: `app/libs/xms-wearable-lib_1.4_release.aar`
- Copyright: Xiaomi Inc.
- License: Proprietary Xiaomi Vela / Mi Fitness Wearable SDK License Terms.
- Notes: This binary library provides Android-to-wearable communication via Mi Fitness Interconnect (`com.xiaomi.xms.wearable.*`). It is not covered by the MIT License. Any redistribution, modification, or commercial use is subject to Xiaomi's applicable developer terms.
- Signing note: The repository includes a default development keystore (`keystore/keystore.jks`) matching the Xiaomi XMS SDK demo certificate required by Mi Fitness Interconnect on stock setups. Maintainers may override signing credentials via `VIETNAV_KEYSTORE_PATH`, `VIETNAV_KEYSTORE_PASS`, `VIETNAV_KEY_ALIAS`, and `VIETNAV_KEY_PASS`.

---

## External Binary SDKs

### Google Play Services Location

- Artifact: `com.google.android.gms:play-services-location` (21.3.0)
- Copyright: Google LLC
- License: Android Software Development Kit License / Google APIs Terms of Service.
- Source: Google Maven Repository (`https://maven.google.com/`).

---

## Open-Source Dependencies

### Apache License 2.0

The following libraries and build plugins are licensed under the Apache License, Version 2.0 (`https://www.apache.org/licenses/LICENSE-2.0`):

- **AndroidX & Jetpack Compose** (`androidx.compose:compose-bom`, `androidx.compose.ui:ui`, `androidx.compose.material3:material3`, `androidx.compose.material:material-icons-extended`, `androidx.compose.ui:ui-tooling-preview`, `androidx.activity:activity-compose`, `androidx.lifecycle:lifecycle-runtime-compose`), Copyright The Android Open Source Project.
- **Kotlin Standard Library, Kotlin Gradle Plugin & Compose Compiler** (`org.jetbrains.kotlin:*`), Copyright JetBrains s.r.o. and Kotlin Programming Language contributors.
- **Kotlinx Coroutines** (`org.jetbrains.kotlinx:kotlinx-coroutines-android`), Copyright JetBrains s.r.o.
- **Android Gradle Plugin** (`com.android.tools.build:gradle`), Copyright The Android Open Source Project.

### Eclipse Public License 1.0

- **JUnit 4** (`junit:junit:4.13.2`, unit test dependency)
- License: Eclipse Public License 1.0 (`https://www.eclipse.org/legal/epl-v10.html`).

### JSON License (Public Domain Dedication)

- **JSON-Java** (`org.json:json:20240303`, unit test dependency)
- License: JSON License / Public Domain (`https://github.com/stleary/JSON-java/blob/master/LICENSE`).

---

## Non-Affiliation and Trademark Disclaimer

VietNav is an independent open-source community project. It is not affiliated with, endorsed by, sponsored by, or officially connected to:

- **Waze Mobile Ltd.** (Waze)
- **Google LLC** (Google Maps, Android, Google Play Services)
- **Xiaomi Inc.** (Xiaomi, Mi Fitness, Xiaomi Smart Band, Xiaomi Watch, Xiaomi Vela)

All product names, logos, and trademarks are the property of their respective owners and are referenced solely for interoperability and identification purposes.
