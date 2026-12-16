# Fork Feature Development Guide (Fast Iteration)

This guide is for future agents/contributors working on this fork (`IhsanLabs/simplex-chat`) to add features faster, especially UI features like "quick replies" and "virtual office".

The goal: **get a working AppImage quickly**, catch simple errors early, and avoid wasting time on full multi-platform builds.

---

## 1) Core rule: choose the smallest build that proves the feature

Do **not** start with full all-platform release builds for UI iteration.

### Build size ladder (fast -> slow)

```text
1. Local quick compile/check (Kotlin/UI only)          [fastest]
2. Fork-only Linux AppImage workflow (CI artifact)     [medium]
3. Full upstream multi-platform build/release workflow [slowest]
```

For Linux desktop testing, **AppImage-only CI** is enough.

---

## 2) Before pushing: classify the change

```text
What changed?
├─ Only UI / strings / Kotlin desktop-common code
│    -> Skip rebuilding Haskell core if possible (dist cache should help)
│
├─ Haskell core / protocol / shared native logic
│    -> Need lib/core rebuild (slow, expected)
│
└─ Build/release scripts / workflows
     -> Test workflow on fork branch first
```

### Examples
- Quick replies / Virtual Office button/modal/text only: mostly UI/Kotlin + strings
- New chat protocol behavior / core API: Haskell/core rebuild required

---

## 3) Local-first workflow (recommended)

Always do a quick local check before pushing a CI build.

### Why
Small compile errors (imports, missing symbols, bad `@Composable` scope) are cheap locally but expensive in CI.

```text
Bad flow (slow)
  push -> wait 30+ min CI -> fail on simple Kotlin error -> fix -> wait again

Good flow (fast)
  quick local compile -> fix immediately -> push -> CI AppImage build
```

### What to check locally (minimum)
- Kotlin compile/syntax issues in changed files
- String/resource names exist (`MR.strings...`, `MR.images...`)
- UI composes in valid scope (`@Composable` context)
- No missing imports / unresolved references

If local toolchain is unavailable, at least do a focused static review of the changed function/block before pushing.

---

## 4) Use the fork-only AppImage workflow first

This fork includes a quick workflow:
- `.github/workflows/appimage-quick.yml`

It builds a Linux x86_64 AppImage and uploads an artifact:
- Artifact name: `simplex-desktop-x86_64-AppImage`

### Trigger
- **Manual only** (`workflow_dispatch`) — this is intentional to avoid accidental/duplicate builds.
- Run it from GitHub Actions: `Actions -> appimage-quick -> Run workflow`, pick the branch.
- Or trigger via API (see section 5).

**Important (avoid wasted CI):**
- **No build runs on `git push`** (push trigger is disabled).
- Trigger **one** run per test (do not dispatch the same ref/commit twice).
- Before dispatching, check recent runs to make sure one is not already in progress for the same commit.

### Download
GitHub Actions run page -> **Artifacts** -> `simplex-desktop-x86_64-AppImage`

> **No release by default.** Do **not** create/publish a GitHub Release unless the user explicitly asks for it. Always ask the user first.

---

## 5) GitHub auth / PAT (local only, NEVER commit)

Sometimes this environment has no GitHub credentials. Use a PAT **only locally** via env var.

```bash
# Store in shell env locally (do NOT commit, do NOT paste in issues/chat logs)
export GH_TOKEN="<YOUR_FRESH_GITHUB_PAT>"

# Push branch (does NOT trigger appimage-quick.yml)
git push https://IhsanLabs:${GH_TOKEN}@github.com/IhsanLabs/simplex-chat.git <branch-name>

# Trigger quick AppImage workflow manually (one run)
curl -sS -X POST \
  -H "Authorization: Bearer ${GH_TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/IhsanLabs/simplex-chat/actions/workflows/appimage-quick.yml/dispatches \
  -d '{"ref":"<branch-name>"}'
```

### Security rules (mandatory)
- **NEVER put a PAT/token in repo files, commits, screenshots, or chat logs.**
- If a token is exposed, **revoke it immediately** and create a fresh one.
- Prefer fine-grained PAT with minimum scope (Actions/Contents on this fork only).

---

## 6) If AppImage CI fails: fix by step (don’t guess)

Check the failed step first, then patch only what’s needed.

```text
Typical failure points
- Configure                    -> workflow/env/script setup issue
- Build and cache Docker image -> Dockerfile/buildx/cache auth/tag issue
- Build lib                    -> Haskell/core/native build issue
- Build AppImage               -> Kotlin/Gradle/UI compile or packaging issue
- Upload AppImage              -> artifact path/workflow issue
```

### Real examples
- Quick replies patch failed at **Build AppImage** (not Build lib) because of Kotlin compile errors:
  - unresolved `SectionView` / `SectionDividerSpaced` / `SectionTextFooter`
  - composable called outside composable context
  Fix: simplify modal UI to valid Compose calls in the correct scope, then rerun.
- Virtual Office patch failed at **Build AppImage** due to Kotlin type mismatch in `SimpleXAPI.kt` (`SharedPreference<String>` vs `SharedPreference<String?>`). Fix types, rerun.
- Optimized workflow failed at **Build and cache Docker image** because GHCR cache ref used uppercase owner (`IhsanLabs/...`) — GHCR image refs must be lowercase. Fix: use `ghcr.io/ihsanlabs/...`.

---

## 7) Why reruns were slow (and what was optimized)

AppImage-only is faster than full releases, but SimpleX core/lib is heavy.

```text
Before (slow every time)
  fresh GitHub runner
    -> rebuild Docker builder image from scratch        (~48 min)
    -> rebuild Haskell lib from scratch                 (~20+ min)
    -> build/package AppImage

After (optimized appimage-quick.yml)
  fresh GitHub runner
    -> restore Docker image cache (GHA + GHCR registry)  (big win after warm cache)
    -> restore dist-newstyle cache (Haskell objects)     (big win for UI-only changes)
    -> restore ~/.cabal/store cache                      (already present)
    -> rebuild only what changed
    -> package AppImage
```

### Caching layers now in `appimage-quick.yml` (important)

```text
1) Docker build image layers (Buildx)
   - cache-from: type=gha
   - cache-from: type=registry,ref=ghcr.io/ihsanlabs/simplex-chat-build-cache:22.04-x86_64-ghc9.6.3-<week>
   - cache-from: previous week registry cache
   - cache-to:   type=gha,mode=max
   - cache-to:   type=registry,ref=...-<week>,mode=max

2) Cabal store
   - ~/.cabal/store (actions/cache)

3) Haskell build output
   - dist-newstyle (actions/cache)
   - key includes cabal/project hashes + Haskell source/def hashes
   - restore-keys allow fallback

4) Built native Linux lib (biggest win for UI-only changes)
   - apps/multiplatform/common/src/commonMain/cpp/desktop/libs/linux-x86_64 (actions/cache)
   - exact key on Haskell inputs + build script
   - when cache hits, "Build lib" is skipped (no 25-min cabal build/link)
```

### Notes / caveats
- **First run after cache changes is a warm-up** (may still be slow while caches are being populated).
- Docker/GHCR cache needs workflow permissions for packages (`permissions: packages: write`) and GHCR login.
- GHCR cache image name must be **lowercase**.
- `dist-newstyle` cache gives the best speedup for **Kotlin/UI-only changes**; Haskell source changes will still rebuild lib (expected).
- `scripts/desktop/build-lib-linux.sh` uses `DIST_DIR` (workflow sets `DIST_DIR=dist-newstyle`) so cache path matches.

---

## 8) Practical checklist for future feature work

```text
[ ] Identify scope (UI-only vs core change)
[ ] Create/use a separate feature branch (do NOT mix unrelated features on one branch)
[ ] Make smallest possible patch
[ ] Quick local compile/check (do this before any CI/AppImage build)
[ ] Test locally (run and verify the feature flow yourself)
[ ] Ask user to confirm: "local test looks okay?" (get explicit OK before deploy)
[ ] Only after user OK: push branch
[ ] Trigger appimage-quick workflow ONCE manually (workflow_dispatch)
[ ] Confirm only 1 run is active for the commit; cancel duplicate if accidental
[ ] Download AppImage artifact and test again
[ ] If fail: fix by failed step, rerun (one run only)
[ ] Do NOT create GitHub Release unless user explicitly asks
[ ] Only after user asks: publish release/AppImage
```

### Mandatory rules (learned)
- **Do not blindly deploy to AppImage/CI before local testing.**
- **Do not trigger AppImage/release builds until the user confirms local test is OK.**
- **Do not create a GitHub Release unless the user asks. Always ask first.**
- **Use a separate branch per feature** (e.g. `feat/quick-replies`, `feat/virtual-office-presence`).
- **Never trigger duplicate builds.** AppImage builds are manual only (`workflow_dispatch`). Push does not start a build; dispatch one run per test and do not dispatch the same ref/commit twice.

---

## 9) Release note (fork)

- Full multi-platform releases on a fork may fail/incomplete without signing secrets and platform-specific credentials.
- For feature iteration, prefer **AppImage artifact first**.
- **Do not publish a GitHub Release unless the user explicitly asks.** Ask first.
- If/when user asks to publish, publish only after the AppImage is tested.

---

## 10) Security note

Never commit tokens or paste them into issues/chat logs.
If a token is exposed, revoke it immediately and create a new one.
