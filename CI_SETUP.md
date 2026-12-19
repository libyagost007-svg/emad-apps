# CI / APK build via GitHub Actions

Workflow file: `.github/workflows/android.yml`

## What it does
- **On every push / PR to `main`** and on manual run (`workflow_dispatch`):
  - JDK 17 (Temurin) + Android SDK (platform-34, build-tools 34.0.0).
  - `./gradlew testDebugUnitTest` — unit tests.
  - `./gradlew assembleDebug` — builds the debug APK.
  - Renames it to **`StatusMonitor-V1.0.1.apk`** and uploads it as a downloadable
    **artifact** (plus the unit-test HTML report).
  - Writes a build/test summary to the run's **Summary** page.
- **Instrumented tests** run in a parallel job on an Android emulator
  (API 29, x86_64). It is `continue-on-error` so a flaky emulator never blocks the
  APK — this is the "where a suitable environment is available" part.
- **On pushing a tag `v*`** (e.g. `v1.0.1`): everything above **plus** a
  **GitHub Release** is created for that tag with the APK attached.

## Jobs
- `build` — unit tests + **debug** APK on every push/PR (no secrets needed; debug
  key is auto-generated).
- `instrumented-tests` — Room instrumented test on an emulator (`continue-on-error`).
- `release` — on a `v*` tag only: builds **debug + signed release**, verifies the
  release signature with `apksigner`, writes SHA-256 checksums, uploads everything,
  and publishes a GitHub Release. Needs the signing secrets below.

## Release signing (GitHub Secrets)

Signing data is read **only** from environment variables that CI fills from GitHub
Secrets (see `app/build.gradle.kts` → `signingConfigs`). **Nothing** sensitive is in
the repo; `.gitignore` blocks `*.jks`, `*.keystore`, `keystore.properties`,
`google-services.json`, `*.pem`, etc.

### 1. Create a keystore (once, on your machine — keep it private, never commit it)
```bash
keytool -genkeypair -v \
  -keystore statusmonitor-release.jks \
  -alias statusmonitor \
  -keyalg RSA -keysize 2048 -validity 10000
# You'll be prompted for the store password, key password, and your details.
```

### 2. Base64-encode the keystore (so it can live in a secret)
```bash
base64 -w0 statusmonitor-release.jks > keystore.b64    # Linux
# macOS: base64 -i statusmonitor-release.jks -o keystore.b64
```

### 3. Add 4 repository secrets
Repo → **Settings → Secrets and variables → Actions → New repository secret**:

| Secret name | Value |
|-------------|-------|
| `KEYSTORE_BASE64` | the full contents of `keystore.b64` |
| `KEYSTORE_PASSWORD` | the keystore (store) password |
| `KEY_ALIAS` | `statusmonitor` (the alias used above) |
| `KEY_PASSWORD` | the key password |

Then delete the local `keystore.b64` (and keep `statusmonitor-release.jks` somewhere
safe and backed up — losing it means you can't ship updates under the same signature).

### What the release job verifies
- `apksigner verify --print-certs` on `StatusMonitor-V1.0.1.apk` — **the job fails if
  the signature is invalid**, so a broken signing never produces a "successful" run.
- `sha256sum` for each APK → `*.sha256`, attached to the Release.

## Upload to GitHub
From the project root:

```bash
git init
git add .
git commit -m "Status Monitor v1.0.1"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

Then watch the build under the repo's **Actions** tab. When the `build` job turns
green, open it and download **StatusMonitor-V1.0.1-apk** from the **Artifacts**
section.

## Cut a release (gets you a direct download link)
```bash
git tag v1.0.1
git push origin v1.0.1
```
After the tagged run succeeds, the **signed** release APK, the debug APK, and their
`.sha256` checksums appear under **Releases**. Direct download:

```
https://github.com/<your-username>/<your-repo>/releases/download/v1.0.1/StatusMonitor-V1.0.1.apk
```

> These links only exist **after** the tagged workflow run has completed
> successfully on GitHub (including a passing `apksigner verify`). Nothing here
> pre-builds or pre-signs an APK locally, and no build/signature success is claimed
> until that run actually passes.
