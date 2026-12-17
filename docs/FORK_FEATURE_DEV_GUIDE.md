# Fork Feature Dev Guide (compact)

Fork: **HikmahTech-Official/simplex-chat**
- `origin` = this fork, `old-origin` = IhsanLabs, `upstream` = simplex-chat/simplex-chat
- One feature per branch: `feat/<name>`

## 0. Non-negotiable rules
- Classify the change (UI-only vs Haskell/core) **before** building.
- Compile + run locally before any CI/AppImage build.
- Ask the user for an explicit "local test OK" before deploying.
- AppImage workflow is **manual only** (`workflow_dispatch`): one run per commit, never duplicate.
- Never publish a GitHub Release unless explicitly asked.
- Never commit tokens/PATs.

## 1. Classify
| Change | Build impact |
|---|---|
| Kotlin UI / strings / prefs only | Reuse existing native libs; fast local run |
| Haskell core / protocol / commands | Native libs must be rebuilt; expect a slow build |
| Workflow / build scripts | Test on a fork branch first |

## 2. Local build & run (copy/paste)

### 2.1 One-time machine setup

**GUI-capable JDK** (a headless-only JDK fails with `HeadlessException`):
```bash
sudo apt-get install -y openjdk-21-jre   # provides libawt_xawt.so
export DISPLAY=:0.0                      # required by :desktop:run
```

**Prebuilt native libs** (v7.1.8 matches this app version):
```bash
curl -L -o /tmp/simplex718.deb \
  https://github.com/simplex-chat/simplex-chat/releases/download/v7.1.8/simplex-desktop-ubuntu-22_04-x86_64.deb
mkdir -p /tmp/simplex-deb && dpkg-deb -x /tmp/simplex718.deb /tmp/simplex-deb
cp /tmp/simplex-deb/opt/simplex/lib/app/resources/*.so* \
  apps/multiplatform/common/src/commonMain/cpp/desktop/libs/linux-x86_64/
```

**Packaging symlink:**
```bash
mkdir -p apps/multiplatform/build/links
ln -sfn ../../common/src/commonMain/cpp/desktop/libs/linux-x86_64 \
  apps/multiplatform/build/links/linux-x64
```

**nanohttpd submodule** (must contain real source files):
```bash
git submodule update --init --recursive apps/multiplatform/external/nanohttpd/upstream
# If the directory has only .git but no sources:
git -C apps/multiplatform/external/nanohttpd/upstream reset --hard HEAD
```

**Minimal Android SDK stub** (Gradle configures `:android` even for desktop builds; use a persistent path so it survives reboot):
```bash
SDK="$HOME/.local/share/fake-android-sdk"
mkdir -p "$SDK/platforms/android-36"
for v in 23.1.7779620 27.0.12077973; do
  mkdir -p "$SDK/ndk/$v"
  printf 'Pkg.Desc = Android NDK\nPkg.Revision = %s\n' "$v" > "$SDK/ndk/$v/source.properties"
done
cd apps/multiplatform
cp -n local.properties.example local.properties
printf '\nsdk.dir=%s\n' "$SDK" >> local.properties
```

**Proxy** (only if downloads are blocked; keep in `~/.gradle/gradle.properties`, outside the repo):
```properties
systemProp.https.proxyHost=<HOST>
systemProp.https.proxyPort=<PORT>
systemProp.https.proxyUser=<USER>
systemProp.https.proxyPassword=<PASS>
systemProp.http.proxyHost=<HOST>
systemProp.http.proxyPort=<PORT>
systemProp.http.proxyUser=<USER>
systemProp.http.proxyPassword=<PASS>
systemProp.jdk.http.auth.tunneling.disabledSchemes=
systemProp.jdk.http.auth.proxying.disabledSchemes=
```

### 2.2 Run
```bash
cd apps/multiplatform
DISPLAY=:0.0 ./gradlew :desktop:run
```
Timing (agent can quote this to the user):

| Situation | Local `:desktop:run` | Notes |
|---|---|---|
| Dependencies already cached | ~0 sec download | Downloads only for new artifacts |
| Same branch re-run (warm cache) | ~1–2 min | Tasks `UP-TO-DATE` |
| New branch, Kotlin/UI changed | ~3–6 min | Full Kotlin recompile |
| Haskell/core changed, libs missing | 25+ min | Native lib rebuild required |

AppImage CI: ~20–45 min with warm caches; 60+ min cold.

### 2.3 Verify
- Window titled `SimpleX` appears; inspect the feature UI (screenshot + OCR if images can't be viewed).
- `xdotool search --name SimpleX getwindowname %@`
- `[SKIKO] ... Cannot create Linux GL context` is benign — it falls back to software rendering.

### 2.4 Fixes for common failures
| Error | Fix |
|---|---|
| `SDK location not found` / `Directory does not exist` | Fake SDK missing (common after VM reboot: `/tmp` wiped). Recreate persistent stub + repoint `local.properties` (below). |
| `NDK not configured` | Same as above — NDK stubs live inside the fake SDK. |
| `nanohttpd sources are missing` | `git -C .../nanohttpd/upstream reset --hard HEAD` |
| `HeadlessException` | Install full `openjdk-21-jre` and set `DISPLAY` |
| `Could not find ...jar` | Configure proxy in `~/.gradle/gradle.properties`; clear stale Gradle cache if needed |

**After VM reboot (fix I used):** `/tmp/fake-android-sdk` disappeared, so Gradle failed with `SDK location not found`. Recreated at a persistent path and repointed `local.properties`:
```bash
SDK="$HOME/.local/share/fake-android-sdk"
mkdir -p "$SDK/platforms/android-36"
for v in 23.1.7779620 27.0.12077973; do
  mkdir -p "$SDK/ndk/$v"
  printf 'Pkg.Desc = Android NDK\nPkg.Revision = %s\n' "$v" > "$SDK/ndk/$v/source.properties
done
cd apps/multiplatform
grep -q '^sdk.dir=' local.properties \
  && sed -i "s|^sdk.dir=.*|sdk.dir=$SDK|" local.properties \
  || printf '\nsdk.dir=%s\n' "$SDK" >> local.properties
```
(`local.properties` is local-only, not committed.)

## 3. CI AppImage (only after user confirms local test)
- Workflow: `.github/workflows/appimage-quick.yml` — `workflow_dispatch` only; push does not trigger it.
- Artifact: `simplex-desktop-x86_64-AppImage` (run page → Artifacts).
- One run per commit; check Actions first to avoid duplicates. **No Release unless asked.**

## 4. GitHub auth (local only)
```bash
export GH_TOKEN="<FINE_GRAINED_PAT>"          # never commit or paste into logs
git push origin <branch>                       # credential helper / env only
curl -sS -X POST -H "Authorization: Bearer ${GH_TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/HikmahTech-Official/simplex-chat/actions/workflows/appimage-quick.yml/dispatches \
  -d '{"ref":"<branch>"}'
```

## 5. Feature checklist
```
[ ] Scope: UI-only or core change?
[ ] Separate branch feat/<name>
[ ] Smallest possible patch
[ ] Local compile + run; verify feature flow
[ ] Get explicit user OK
[ ] Push branch; dispatch AppImage workflow ONCE
[ ] Test downloaded artifact; fix by failed step if needed
[ ] Publish release ONLY if explicitly requested
```
