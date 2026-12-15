# Fork Feature Development Guide (Fast Iteration)

This guide is for future agents/contributors working on this fork (`IhsanLabs/simplex-chat`) to add features faster, especially UI features like "quick replies".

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
│    -> Skip rebuilding Haskell core if possible
│
├─ Haskell core / protocol / shared native logic
│    -> Need lib/core rebuild (slow, expected)
│
└─ Build/release scripts / workflows
     -> Test workflow on fork branch first
```

### Examples
- Quick replies button/modal/text only: mostly UI/Kotlin + strings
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
- Push to `feat/*` branch (or the configured branch), or
- Run manually from GitHub Actions (`workflow_dispatch`)

### Download
GitHub Actions run page -> **Artifacts** -> `simplex-desktop-x86_64-AppImage`

---

## 5) If AppImage CI fails: fix by step (don’t guess)

Check the failed step first, then patch only what’s needed.

```text
Typical failure points
- Configure           -> workflow/env/script setup issue
- Build lib           -> Haskell/core/native build issue
- Build AppImage      -> Kotlin/Gradle/UI compile or packaging issue
- Upload AppImage     -> artifact path/workflow issue
```

### Example (real)
A quick-replies patch failed at **Build AppImage** (not Build lib) because of Kotlin compile errors:
- unresolved `SectionView` / `SectionDividerSpaced` / `SectionTextFooter`
- composable called outside composable context

Fix: simplify modal UI to valid Compose calls in the correct scope, then rerun.

---

## 6) Why reruns can still be slow (and how to improve)

AppImage-only is faster than full releases, but still slow because SimpleX core/lib is heavy.

```text
Time breakdown (typical)
- Docker/setup overhead
- Haskell core/lib build (heavy)
- Gradle/Kotlin packaging (medium)
```

### Caching status (important)
- `~/.cabal/store` cache helps dependency rebuilds
- Gradle cache may be missing/incomplete depending on workflow
- `dist-newstyle` is not always cached (big/stale tradeoff)

This means reruns can still take a while.

---

## 7) Future speed improvements (recommended)

### A. Add Gradle cache to quick workflow (easy win)
Cache:
- `~/.gradle/caches`
- `~/.gradle/wrapper`
- project `.gradle` / Gradle build cache dirs (as appropriate)

This speeds up `Build AppImage` reruns.

### B. Skip Haskell core rebuild for UI-only changes (best win)
For UI-only changes:
- reuse prebuilt desktop libs from a matching release/tag
- place them in expected `apps/multiplatform/.../libs/linux-x86_64/`
- run only Gradle/AppImage packaging

This avoids the slowest step.

### C. Add a "compile-only" CI gate before packaging
```text
Compile Kotlin/Desktop only  -> pass? -> build AppImage
                           -> fail? -> stop fast
```

Catches most UI mistakes in minutes.

### D. Keep feature branches small
- one feature/fix per commit
- push after quick local check
- avoid mixing UI patch + workflow refactor + unrelated changes in one run

---

## 8) Practical checklist for future feature work

```text
[ ] Identify scope (UI-only vs core change)
[ ] Make smallest possible patch
[ ] Quick local compile/check (do this before any CI/AppImage build)
[ ] Test locally (run and verify the feature flow yourself)
[ ] Ask user to confirm: "local test looks okay?" (get explicit OK before deploy)
[ ] Only after user OK: push branch
[ ] Run appimage-quick workflow
[ ] Download AppImage artifact and test again
[ ] If fail: fix by failed step, rerun
[ ] Only after success: consider full release builds
```

### Mandatory rule (learned from quick-replies)
- **Do not blindly deploy to AppImage/CI before local testing.**
- **Do not trigger AppImage/release builds until the user confirms local test is OK.**

---

## 9) Release note (fork)

- Full multi-platform releases on a fork may fail/incomplete without signing secrets and platform-specific credentials.
- For feature iteration, prefer **AppImage artifact first**.
- Publish a GitHub Release only after the AppImage is tested.

---

## 10) Security note

Never commit tokens or paste them into issues/chat logs.
If a token is exposed, revoke it immediately and create a new one.
