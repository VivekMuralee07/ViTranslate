# Release signing

In-app updates only work if every release APK is signed with **the same key**: Android refuses an update signed with a different key. So keep this key safe, back it up, and never commit it (the repository is public).

| File (git-ignored) | What it is |
|---|---|
| `signing/vitranslate-release.jks` | PKCS12 keystore, alias `vitranslate`, RSA 4096, valid 100 years |
| `signing/keystore.properties` | `storeFile`, `storePassword`, `keyAlias`, `keyPassword` for local release builds |

Certificate SHA-256 fingerprint:
`96:AD:B8:20:BA:B1:85:A1:77:72:90:65:E5:16:04:35:2D:28:D1:0C:BB:71:B5:12:F3:C7:1C:52:5F:63:FA:54`

## CI (GitHub Actions)

`.github/workflows/release.yml` signs releases with these repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `base64 -w0 signing/vitranslate-release.jks` |
| `RELEASE_KEYSTORE_PASSWORD` | `storePassword` from `keystore.properties` |
| `RELEASE_KEY_ALIAS` | `vitranslate` |
| `RELEASE_KEY_PASSWORD` | `keyPassword` from `keystore.properties` |

## Local release build

With both files in `signing/`:

```sh
./gradlew :app:assembleRelease -PversionCode=150 -PversionName=0.2.50
```

## If the key is lost

Installed copies can no longer be updated. A new key means everyone uninstalls once and installs the new build.
