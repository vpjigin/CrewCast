# Releasing Crewcast

Installers are built in GitHub Actions ([`.github/workflows/release.yml`](../.github/workflows/release.yml)). Each platform produces a fixed filename under `dist/`:

| Artifact |
|----------|
| `Crewcast-macos-arm64.dmg` |
| `Crewcast-macos-x64.dmg` |
| `Crewcast-windows-x64.msi` |
| `Crewcast-linux-x64.deb` |
| `Crewcast-android-tv.apk` |

Set **`CREWCAST_RELEASE_VERSION`** (optional locally) to the tag without forcing a Maven bump — e.g. `1.0.0` or `v1.0.0-rc1`.

## Signing key for the TV app (once)

Android only updates an app when the new version is signed with the same key. If the key is lost, everyone has to
uninstall the TV app before they can install a newer one. Keep the key and its password in a safe place, with a
backup, and never in this repository.

```bash
mkdir -p ~/keys
keytool -genkeypair -keystore ~/keys/crewcast-tv.jks -alias crewcast -keyalg RSA -keysize 4096 \
  -validity 10000 -dname "CN=Solocrew"
```

Then add two secrets on GitHub under **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|--------|-------|
| `TV_KEYSTORE_BASE64` | The key file as text. On a Mac, `base64 -i ~/keys/crewcast-tv.jks \| pbcopy` puts it on the clipboard |
| `TV_KEYSTORE_PASSWORD` | The password you chose |

The release stops with an error if they are missing.

## Cut a release (tag)

1. Ensure **`main`** (or your release branch) passes CI (`mvn -B verify -DexcludedGroups=e2e`).
2. Run **e2e tests locally** before tagging (ffmpeg + ffprobe on `PATH`, Playwright Chromium installed):
   ```bash
   mvn -pl server test -Dgroups=e2e
   ```
   Full server suite: `mvn -pl server test`. Optional ffmpeg download smoke test: add `-Dcrewcast.ffmpeg.e2e=true` (macOS, network).
3. Choose a tag **`v*`** (example: `v1.0.0`). Tags with a **hyphen** (example: `v1.0.0-rc1`) are published as **GitHub prereleases**.
4. Create and push the tag:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
5. The **Release** workflow builds all four installers and the TV app, writes **`SHA256SUMS.txt`**, and creates a **GitHub Release** for that tag (not a draft).
6. When it finishes, **Deploy GitHub Pages** runs again and puts the new TV app at `https://vpjigin.github.io/CrewCast/tv.apk`, the short address people type on their TV.

## Dry run (no release published)

Push a branch under **`ci-dryrun/`** (works even before `release.yml` is on the default branch, as long as the workflow file exists on the branch you push):

```bash
git push origin HEAD:refs/heads/ci-dryrun/my-packaging-test
```

1. Open **Actions** → the **Release** run for that push.
2. Download installers from **workflow artifacts** (one per platform).
3. The **publish** job is skipped — it runs only for **`v*`** tag pushes.

Optional: **workflow_dispatch** (enter a version, build artifacts only) appears in the Actions UI after **`release.yml` is on the default branch**. It also does not publish a release.

## Fix a bad release

1. On GitHub: **Releases** → open the bad release → **Delete release** (choose whether to delete the tag).
2. Locally (if the tag remains):
   ```bash
   git push origin :refs/tags/v1.0.0
   git tag -d v1.0.0
   ```
3. Fix the problem, tag again, and push.

## Local packaging (optional)

```bash
./packaging/build-macos.sh          # macOS only
./packaging/build-linux.sh          # Linux x64 only
pwsh packaging/build-windows.ps1    # Windows x64 only
```

Use the same **`CREWCAST_RELEASE_VERSION`** as the tag when testing version strings.
