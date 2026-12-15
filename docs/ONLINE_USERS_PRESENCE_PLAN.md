# Online Users / Team Presence (Virtual Office) — Plan & Tracking

> Status: **PLANNED (not implemented)**
> Branch: `feat/quick-replies` (current working branch)  
> Last updated: 2026-12-15 (session handoff doc)

## 1) User request (what we need)

- A **separate window** (or integrated panel) that shows **who is online**.
- Show all “online users/profiles” for a virtual office team.
- Users need visible states like: **online / away / not available / offline**.
- Goal: reduce loneliness/confusion in a virtual team operating in SimpleX.

**Interpretation for implementation (important):**
SimpleX has no built-in global presence protocol. “Profiles” in SimpleX code usually means local user profiles (`User`), but the virtual-office need is about **people/team members**. The practical target is:
- show **team members (contacts/group members)** + **self** with presence state
- optionally support multiple local profiles later
- do **not** claim real network-presence unless protocol-backed

---

## 2) Merge/sync status (fork maintenance)

### Done locally (this session)
- Added upstream remote: `https://github.com/simplex-chat/simplex-chat.git`
- Fetched upstream: `upstream/master` = `93d90fa1555a1a34fab40f4bd12aacbfe7a3a714`
- Updated local `master`: fast-forward `8ffd10c..93d90fa` (store-service docs/scripts only)
- Merged `master` into `feat/quick-replies` (clean merge, no conflicts)

### Not done (blocked in this environment)
- `git push origin master` / `git push origin feat/quick-replies` failed: no GitHub credentials in this environment.
- User should push from an authenticated machine/session.

Commands to push:
```bash
git push origin master
git push origin feat/quick-replies
```

---

## 3) Codebase analysis (relevant current state)

### What exists
- **Local profiles/users**: `ChatModel.users` (`User` objects) and user picker UI.
  - `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/model/ChatModel.kt` (`data class User`, users list, `currentUser`)
  - `.../views/chatlist/UserPicker.kt` shows local profiles and remote hosts.
- **Contacts/groups**: `ChatInfo.Direct` / `ChatInfo.Group`, contact has `activeConn`, `connStatus`, `ready`, etc.
  - `ChatModel.kt` (`Contact`, `Connection`, `ConnStatus.Ready`)
- **No presence model** found for “online/away/dnd/last seen” in common UI model.
  - `UserNetworkInfo` exists but means **local device network state** (`online: Boolean`, network type), not social presence.
- **Desktop windowing** exists (Compose Desktop window/app state).
  - `apps/multiplatform/desktop/src/.../DesktopApp.kt`, `simplexWindowState`
- **Multiplatform UI** is mostly in `apps/multiplatform/common/.../views/`.

### Constraint (important)
SimpleX is decentralized/private; there is no standard “presence server”. Any real “online now” status must be explicitly signaled by clients. 
So MVP should be honest:
- **Manual status** (set by user) = reliable
- **Activity-derived status** (recent chat activity / connection readiness) = heuristic only, labeled as such

---

## 4) Recommended approach (compact, practical)

## MVP (recommended first): “Virtual Office” presence panel (group-based, no protocol change)

### Why this is appropriate
- Minimal risk, no core protocol changes.
- Works for a real team that already has a shared SimpleX group (“office/team group”).
- Can ship as fork feature quickly; testable locally.

### How it works
1. Add a **Virtual Office** panel/window (desktop: separate window; mobile: screen/modal).
2. User picks a **source group** (team group) from existing joined groups.
3. Panel shows:
   - **Me (current profile)**: manual status selector (`Online / Away / Busy / Offline`) + optional status note.
   - **Group members**: list with derived status.
4. Status source (MVP):
   - **Self**: locally stored manual status (per profile + per group) in app prefs/store.
   - **Others (same fork, optional enhancement)**: parse special status messages sent to the group, e.g. invisible/structured text marker:
     - `[presence] {"v":1,"status":"away","note":"Lunch"}`
     - sent as normal message OR (better later) custom chat item/data message if supported.
   - **Fallback (default, no protocol)**: show **Unknown / Recently active** using latest visible activity timestamp (`chatTs` / last item time) when available; never claim exact “online”.
5. Refresh manually + refresh on chat updates.

### Data model (MVP, local only)
```kotlin
enum class PresenceStatus { ONLINE, AWAY, BUSY, OFFLINE, UNKNOWN }

data class PresenceEntry(
  val key: String,           // user/groupMember/contact key
  val displayName: String,
  val image: String?,
  val status: PresenceStatus,
  val note: String? = null,
  val lastSeenTs: Instant? = null,
  val isSelf: Boolean = false,
  val source: String         // "manual" | "message" | "activity-heuristic"
)
```

Persist local self status in prefs (JSON), e.g.:
- key: `presenceSelfStatus.<profileId>.<groupId>`
- value: `{status, note, updatedAt}`

### UI placement options
- **Desktop (best for “separate window”)**: menu/button “Virtual Office” opens a new Compose Desktop window.
- **Multiplatform fallback**: a screen opened from ChatList toolbar/menu (integrated).

Recommendation: implement **integrated panel first** (common code), then add **desktop separate window launcher** (small desktop-only wrapper).

---

## 5) Phase 2 (real shared presence, still lightweight)

After MVP is validated by user:
- Add a dedicated “presence message” format (hidden/control message) so other users on same fork auto-update.
- Add heartbeat/auto-away:
  - app active => online
  - idle timeout => away
  - app closed/network down => offline (last seen)
- Optional: per-team group binding remembered.
- Optional: show local profiles presence too (multi-profile desktop setups).

**Caution:** avoid noisy timeline spam. Presence updates should be hidden/control messages or rate-limited.

---

## 6) Wireframe (MVP)

### A) Separate desktop window (recommended for virtual office)
```text
+------------------------------------------------------------------+
| SimpleX Virtual Office                                      _ [] X|
+------------------------------------------------------------------+
| Team source: [ Team Office (group) ▼ ]                 [Refresh]  |
| My status:   (●) Online  (◐) Away  (◌) Busy  (○) Offline         |
| Note:        [ Working on support tickets............. ] [Save]  |
+------------------------------------------------------------------+
| ONLINE (2)                                                       |
|  ●  Alice (you)      Working on support tickets      now         |
|  ●  Bob              Reviewing PR                    2 min ago   |
|                                                                  |
| AWAY (1)                                                         |
|  ◐  Carol            Lunch                           15 min ago  |
|                                                                  |
| BUSY (1)                                                         |
|  ◌  Dave             Deep work / DND                 5 min ago   |
|                                                                  |
| OFFLINE / UNKNOWN (4)                                            |
|  ○  Erin             last activity: 2h ago           heuristic   |
|  ○  Frank            last activity: yesterday        heuristic   |
|  ○  Grace            unknown                                     |
|  ○  Mallory          unknown                                     |
+------------------------------------------------------------------+
| Tip: Manual status is accurate. Others show "recent activity"     |
| unless they also use this fork's presence updates.               |
+------------------------------------------------------------------+
```

### B) Integrated panel (inside chat list / drawer)
```text
+------------------------------------------+
| Chats                          [👥][+][⚙]|
+------------------------------------------+
| Virtual Office: Team Office   [Open ↗]   |
| ● You: Online  | 2 online, 1 away        |
+------------------------------------------+
| Search chats...                          |
|------------------------------------------|
| @Alice ...                               |
| @Bob   ...                               |
| Team Office (group) ...                  |
+------------------------------------------+

[Open ↗] opens the full presence window/panel
```

### C) Compact row design (member item)
```text
[avatar]  Name / role-ish label          status dot + text
          note / last seen               right side
-----------------------------------------------------------
[ A ]     Alice (you)                    ● Online
          Working on support tickets     now
```

---

## 7) Files likely to change (when implementing)

### Common (shared UI/model) — main work
- `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/model/ChatModel.kt`
  - presence model/types (or new small model file)
- `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/model/SimpleXAPI.kt`
  - prefs for self presence (or use existing prefs pattern)
- `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/views/chatlist/ChatListView.kt`
  - entry point button/menu to open Virtual Office panel
- `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/views/chatlist/...` (new view file)
  - e.g. `VirtualOfficeView.kt` / `PresenceListView.kt`
- `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/platform/Core.kt` or prefs helper (if needed)
- `.../commonMain/moko-resources/base/strings.xml`
  - UI strings

### Desktop-only (separate window launcher)
- `apps/multiplatform/common/src/desktopMain/kotlin/chat/simplex/common/DesktopApp.kt` (or new desktop window helper)
- possibly `.../desktopMain/kotlin/chat/simplex/common/views/...`

### Optional protocol/message integration (phase 2)
- chat send/receive handling where chat items/messages are processed (careful; avoid noisy behavior)

---

## 8) Implementation steps (next session checklist)

1. [ ] Confirm UX choice with user: **separate window (desktop)** vs **integrated panel** vs **both** (recommended: both, integrated first).
2. [ ] Confirm meaning of “profiles/users”: team contacts in a selected group, or local app profiles, or both.
3. [ ] Create feature branch from updated `feat/quick-replies` (or continue on it): `feat/virtual-office-presence`.
4. [ ] Add local-only MVP UI + self-status persistence (no network protocol).
5. [ ] Add source selector (group) and member list rendering.
6. [ ] Add heuristic “recent activity” label (do not call it real online unless confirmed).
7. [ ] Local compile/check (`./gradlew -p apps/multiplatform ...` compile target as appropriate).
8. [ ] User tests locally and gives **OK**.
9. [ ] Only after OK: push + run GitHub Actions AppImage workflow.
10. [ ] Update this doc with what was implemented / screenshots / release link.

---

## 9) Risks / gotchas

- **False presence claims**: SimpleX has no native presence; labeling heuristics as “Online” would be misleading.
- **Privacy expectations**: real presence sharing must be explicit opt-in.
- **Message spam**: status broadcasts can clutter chats if implemented as visible messages.
- **Multi-profile complexity**: local profiles are separate identities; “all profiles online users” needs precise definition.
- **Desktop vs Android/iOS**: separate window is desktop-natural; mobile needs integrated screen.

---

## 10) Suggested acceptance criteria (MVP)

- User can open “Virtual Office / Team Status” view.
- User can set own status: Online / Away / Busy / Offline + optional note.
- User can pick a team group and see member list.
- Each member shows a clear status label and source (`manual` / `recent activity` / `unknown`).
- No crashes, no message spam, no false “online” claim without signal.
- Works on desktop build (primary), no regressions in chat list.
