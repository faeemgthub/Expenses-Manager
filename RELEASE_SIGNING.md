# Release Signing & Keystore Backup Guide

Expense Manager release builds are signed with **one private release keystore** stored exclusively as GitHub Actions secrets — never committed to Git and never signed with the debug keystore.

The in-app updater (`AppUpdateManager`) verifies that every downloaded APK matches the installed app's signing certificate SHA-256 fingerprint (`signingSha256`) and file digest (`apkSha256`) before allowing an update. Losing this keystore means future APKs cannot update existing installations in-place.

---

## 1. Generate the Private Release Keystore (One-Time Setup)

Run this command on a trusted personal machine (outside the repository folder):

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -storetype PKCS12 \
  -alias upload \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=Expense Manager,O=Personal,C=IN"
```

- Use a **strong, unique** keystore password and key password (20+ random characters stored in your password manager).
- Keep `-alias upload` — `app/build.gradle.kts` (`signingConfigs.release`) expects `keyAlias = "upload"`.
- Record the certificate SHA-256 fingerprint right away:

```bash
keytool -list -v -keystore my-upload-key.jks -alias upload | grep SHA256
```

---

## 2. Add Keystore & Passwords to GitHub Actions Secrets

Base64-encode the keystore without line wraps:

```bash
# Linux / macOS
base64 -w 0 my-upload-key.jks > release-keystore.b64
# (On macOS if -w is unsupported: base64 -i my-upload-key.jks | tr -d '\n' > release-keystore.b64)
```

In your GitHub repository (`faeemgthub/Expenses-Manager`):
1. Open **Settings → Secrets and variables → Actions → New repository secret**.
2. Create these three secrets:
   - **`RELEASE_KEYSTORE_BASE64`**: contents of `release-keystore.b64`
   - **`RELEASE_STORE_PASSWORD`**: your keystore store password
   - **`RELEASE_KEY_PASSWORD`**: your `upload` key password
3. Delete `release-keystore.b64` from disk immediately (`shred -u release-keystore.b64` or `rm -f release-keystore.b64`).

The CI workflow (`.github/workflows/build-apk.yml`) decodes `RELEASE_KEYSTORE_BASE64` into `${RUNNER_TEMP}` during the build, builds `:app:assembleRelease` (`debuggable=false`, R8 minified, resource-shrunk, `arm64-v8a`), embeds `signingSha256` and `apkSha256` into `update-manifest.json`, and shreds the temp file in an `if: always()` step.

---

## 3. How to Back Up the Release Keystore Safely

Follow a **3-2-1 offline backup** rule — never commit `my-upload-key.jks` to GitHub or email it in plaintext:

1. **Primary Vault**: Attach `my-upload-key.jks` + its `STORE_PASSWORD`, `KEY_PASSWORD`, alias (`upload`), and SHA-256 fingerprint inside a reputable encrypted password manager (e.g., Bitwarden / 1Password / KeePassXC).
2. **Offline Copy 1**: Copy `my-upload-key.jks` onto an encrypted USB drive stored in a safe place at home.
3. **Offline Copy 2**: Store a second encrypted copy (e.g., GPG-encrypted archive or encrypted KeePassXC database) on a separate personal cloud drive or second offline medium, with the decryption passphrase stored separately.
4. **Verify Backup Once a Year**: Confirm you can run `keytool -list -v -keystore my-upload-key.jks -alias upload` against your backup copy and that its `SHA256:` output matches your recorded fingerprint.

---

## 4. One-Time Migration from an Older Debug-Signed APK

Android does not allow installing a release-signed APK directly over a debug-signed APK with the same `applicationId` (`com.aistudio.expensemanager.vkxrtm`) because the signing certificates differ. To switch once without losing any data:

1. In your currently installed Expense Manager app:
   - Go to **More → Encrypted Backup & Restore** and create a passphrase-encrypted backup (verify it in the app).
   - If you use **Family Vault**, also export a **Family Vault Migration Bundle** (passphrase-encrypted) so documents & encrypted vault records transfer cleanly.
2. Uninstall the old debug-signed app.
3. Install the new release-signed `ExpenseManager.apk` from GitHub Releases.
4. Restore your Encrypted Backup (and Family Vault Migration Bundle, if used).
5. From that point onward, every new GitHub Actions release build is signed with the same private release keystore and updates in-place via the built-in **App Version & Updates** screen (with automatic `signingSha256` + `apkSha256` verification).
