# Module 19 — GitHub CI/CD, Signing & Release Guide

## 1. Automated Workflows Included
- `.github/workflows/build-apk.yml`: Triggers on `push` (`main` / `master`), PRs, and `workflow_dispatch`. Verifies secret hygiene, runs Node backend tests (`backend/test/backend.test.js`), runs Android Robolectric tests (`./gradlew :app:testDebugUnitTest`), runs Android Lint, builds `app-debug.apk`, verifies package ID (`com.aistudio.auraai.ytkmpq`), generates SHA-256 checksum, and uploads `aura-ai-debug-apk`.
- `.github/workflows/release-apk.yml`: Triggers on tags `v*.*.*` or manual `workflow_dispatch`. Requires production signing secrets and **refuses to publish unsigned production APKs**.

## 2. Production Keystore Secrets (Never Commit Keystores)
Configure these 4 Repository Secrets under **GitHub Repo -> Settings -> Secrets and variables -> Actions**:
1. `ANDROID_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 release-upload-key.jks`).
2. `KEYSTORE_PASSWORD`: Keystore password.
3. `KEY_ALIAS`: Key alias inside the keystore (`upload` recommended).
4. `KEY_PASSWORD`: Private key password.

## 3. Connecting Inside AURA AI App
Open **GitHub CI & APK Control** (`Screen 21`), enter your fine-grained GitHub Personal Access Token (`repo` + `workflow` scopes — stored encrypted in Android Keystore `CryptoVault`), select or create your repository, sync commits/runs/releases, trigger CI builds, inspect logs via **Build Engineer Agent**, and install verified APKs using Android's OS-confirmed package installer.
