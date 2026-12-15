# Direct-Contact Presence / Virtual Office — Plan & Tracking

> Status: **IMPLEMENTED on `feat/direct-contact-presence` (local compile not available; CI verification pending)**
>
> Base branch: `feat/virtual-office-presence` (Virtual Office MVP already committed)
>
> Last updated: 2026-12-15

---

## 1) Goal

Show the current presence of **all my direct contacts across all my local profiles**, in a panel that stays visible while chatting.

```text
My device
  Profile A (work)     ──> Bob-work, Carol
  Profile B (personal) ──> Bob-personal
  Profile C (incognito)──> Dave

Each profile sends only to its own connected direct contacts.
Each profile is a separate identity — no automatic linking.
```

**In scope**
- All local profiles on this device.
- All **connected direct contacts** of each profile.
- Opt-in per profile.
- Fork users only (original SimpleX users cannot set or interpret this).

**Out of scope**
- Unconnected users / all SimpleX users globally (no global ID or presence service exists).
- Linking one human’s multiple profiles (would break SimpleX unlinkability — explicit opt-in only, later).
- Treating SimpleX `connected` as “online”.

**Honesty rule**
- `connected` = handshake + encrypted route ready. It stays true when the app is closed. It is **not** live presence.
- “Online” = a fresh opt-in status signal was received recently. Nothing more.

---

## 2) Merge / sync status

### Done
- `upstream` = `simplex-chat/simplex-chat`, `origin` = `IhsanLabs/simplex-chat`
- `upstream/master` = `93d90fa1555a1a34fab40f4bd12aacbfe7a3a714`
- local `master` fast-forwarded; `feat/virtual-office-presence` pushed
- Virtual Office MVP commits: `7cc384013`, `18e51e104`, `b66b211f1`, `f9a5383c6`

### Not done
- No push of new presence work (not written yet).
- No release, no AppImage upload.

---

## 3) Relevant code facts (verified)

```text
SimpleXAPI.kt
  listUsers(rh)                     :1097
  apiGetChats(rh)                   :1246   uses currentUserId(...)
  CC.ApiGetChats(userId)            :4147   supports explicit user
  CC.ApiSendMessages(...)           :4151   NO userId -> uses active user
  apiSetActiveUser(rh, userId, ...) :1107

Commands.hs
  APIGetChats {userId} -> withUserId' userId ...
  APISendMessages      -> withUser ...        (active user only)
  "/_send "            -> APISendMessages <$> sendRefP ...

ChatModel.kt
  ChatInfo.Direct, Contact, Connection, ConnStatus.Ready / ConnSndReady
  ComposedMessage has no `priority` field (core supports it)
```

**Conclusion:** fan-out needs a **user-scoped send command**. Switching the active user per contact would cause UI reloads, hidden-profile password issues, and races — do not do that.

---

## 4) Presence protocol (fork-only)

### Message payload
```json
{
  "v": 1,
  "kind": "virtual-office-presence",
  "status": "online",
  "note": "",
  "seq": 12,
  "sentAt": 1765812345
}
```

```text
seq       = monotonic counter per sending profile; changes only on real edits
sentAt    = sender clock, display only
receivedAt= receiver clock, used for expiry (never trust sender clock)
```

### Timing rules
```text
Heartbeat:       every 3 min (while status is not Offline)
Stale/Offline:   after 7 min with no heartbeat  (3 min x 2 + margin)
Min send gap:    10 sec
Custom note:     max 80 chars, required to save
```

### Status rules
```text
Online / Away / Busy / Custom  -> manual, heartbeat continues
Offline                        -> one final best-effort send, then stop
Unknown                        -> never received anything from that contact

Fresh heartbeat  -> refresh receivedAt only, keep same text
New seq          -> accept new status/note
Old seq          -> ignore
```

### Send triggers
```text
status or note changed -> send now
app resumes / unlocks  -> send now
network returns        -> send now
presence enabled       -> send now
Offline selected       -> one final best-effort
```

### Delivery
```text
listUsers()
  -> for each profile: apiGetChats(userId)
  -> filter ChatInfo.Direct AND contact ready/sndReady
  -> apiSendMessagesForUser(userId, contact, presenceMessage)
```

Filters out: groups, channels, pending/request contacts, deleted contacts, not-ready connections.

### Receiving
```text
CR.NewChatItems(user = recipientProfile, chatItems = [...])
  -> detect presence marker
  -> presence[recipientProfile.userId][senderContactId] = entry
  -> hide from chat timeline in fork UI
```

Silent/low-priority messages reduce notifications but are **not invisible** — original app users still see raw text. A dedicated control message type is a deeper protocol change, deferred.

---

## 5) Final UI (confirmed by user)

Stacked profile cards. **No “Virtual Office” heading.** Toolbar icon stays exactly where it is now (chat-list top-right action button).

```text
┌─ Work ─────────────────────────● Online─┐
│                                         │
│ [● Online] [◐ Away] [● Busy]            │
│ [○ Offline] [✎ Custom]                  │
│                                         │
│ ┌─────────────────────────────────────┐ │  <- only when Custom selected
│ │ Working from home            [ × ]  │ │
│ └─────────────────────────────────────┘ │
│                                         │
│ CONTACTS                            3   │
│ ● Bob           Online                  │
│ ◐ Sara          Away · In a meeting     │
│ ○ Mike          Offline                 │
└─────────────────────────────────────────┘

┌─ Personal ──────────────────────◐ Away──┐
│ [● Online] [◐ Away] [● Busy] [○ Offline] │
│ CONTACTS                            2   │
│ ● Anna          Online                  │
│ ● David         Online · Available      │
└─────────────────────────────────────────┘
```

**Placement**

```text
Collapsed (desktop):
  no sidebar, no empty column, no extra icon.
  only the existing chat-list toolbar [👥] button.

Open (desktop/tablet):
  right sidebar beside the chat (ModalManager.end), toggled by that button.
  click again -> closes completely, chat expands.

Mobile:
  chat-list toolbar is hidden when a chat is open,
  so add a small [👥] in the chat header -> slide-over drawer.
```

Rules: one card per local profile · status switcher belongs to that profile · custom box only when Custom selected · direct contacts only · online contacts sorted first.

---

## 6) Files to change

```text
NEW
  common/.../model/VirtualOfficePresence.kt
  common/.../model/VirtualOfficePresenceStore.kt

MODIFY
  common/.../model/SimpleXAPI.kt        add ApiSendMessagesForUser, fan-out, marker parse
  common/.../model/ChatModel.kt          ComposedMessage priority, presence filtering hook
  src/Simplex/Chat/Library/Commands.hs   APISendMessages with explicit userId
  src/Simplex/Chat/Controller.hs         command definition if needed
  common/.../views/chatlist/VirtualOfficeView.kt   rewrite as stacked cards
  common/.../views/chatlist/ChatListView.kt        toggle right sidebar
  common/.../App.kt / DesktopApp.kt     desktop end panel + mobile chat-header icon
  commonMain/moko-resources/base/strings.xml
  .github/workflows/appimage-quick.yml   only if a cache gap is found (see gate below)
```

---

## 7) Build-cache gate (mandatory before any workflow run)

Previous builds took **40+ minutes** because unchanged inputs were rebuilt. The fast workflow must reuse caches.

**Current verified state of `.github/workflows/appimage-quick.yml`**
```text
Docker image cache:
  cache-from: type=gha
              registry ref ghcr.io/ihsanlabs/simplex-chat-build-cache:22.04-x86_64-ghc9.6.3-<week>
              + previous week fallback
  cache-to:   type=gha,mode=max
              registry ref <same>,mode=max
  NOTE: GHCR owner must stay lowercase (ihsanlabs). Uppercase broke the cache ref once.

~/.cabal/store cache:
  key: cabal-store-<os>-22.04-<hash cabal.project, simplex-chat.cabal>
  restore-keys: prefix fallback

dist-newstyle cache:
  key: ...-<hash cabal.project, cabal, package.yaml>-<hash src/**, libsimplex.dll.def>
  restore-keys: two prefix fallbacks
```

**Unchangeable across builds (must never rebuild):**
```text
Docker base image layers   -> pinned HASH + GHC + TAG
Haskell dependencies       -> ~/.cabal/store
Unchanged compiled source  -> dist-newstyle (src/** hash)
```

**Rule:** if a cache key, registry ref, or cache path is broken/missing, **fix the workflow first**, then start the workflow again. Never accept a 40-minute rebuild caused by cache loss.

Last successful optimized run: `https://github.com/IhsanLabs/simplex-chat/actions/runs/49541445438`

> A workflow run is started only with explicit user approval. No release or AppImage upload without explicit approval.

---

## 8) Tasklist

```text
[x] 0. BUILD-CACHE GATE (do before any workflow run)
        verified gha + GHCR cache-from/cache-to (lowercase owner), cabal store/dist keys intact
        workflow branch list updated for feat/direct-contact-presence
        unchanged inputs are expected to reuse caches; CI run pending

[x] 1. Create feat/direct-contact-presence from feat/virtual-office-presence

[x] 2. Add presence model + store (per profile, per contact, seq, expiry)

[x] 3. Core: APISendMessages with explicit userId
        Kotlin: ApiSendMessagesForUser -> "/_send as <userId> ..."
        also ApiGetChatsForUser -> "/_get chats as <userId> ..."

[x] 4. Fan-out sender (opt-in per profile) + heartbeat/expiry timers

[x] 5. Receive: parse presence markers, hide from chat timeline (live + loaded history)

[x] 6. Rewrite VirtualOfficeView -> stacked cards + conditional custom box

[x] 7. Wire toolbar [👥] toggle -> right sidebar (desktop) / drawer (mobile)

[x] 8. Add [👥] in chat header on mobile (toolbar hidden while chatting)

[x] 9. Add strings; local compile blocked by no Haskell toolchain + Maven 403

[ ] 10. CI build + user tests locally -> OK

[ ] 11. Only after OK: push + (with explicit OK) run AppImage workflow.
        NO release, NO upload.

[x] 12. Update this doc with final state (no screenshots/artifact yet).
```

---

## 9) Risks / gotchas

```text
False presence    never label `connected` or activity heuristics as "online"
Privacy           real sharing is opt-in per profile
Message spam      silent/low priority + UI filtering; original users still see raw text
Multi-profile     profiles stay separate; linking is a later explicit opt-in
App close         cannot reliably send final offline -> rely on 7-min local expiry
PAT               previously exposed GitHub PAT must be revoked
```

---

## 10) Acceptance criteria

```text
- [x] Open panel from existing toolbar icon; close with same icon; no empty collapsed sidebar
- [x] One card per local profile, no heading
- [x] Each card: Online / Away / Busy / Offline / Custom switcher
- [x] Custom text box appears only when Custom selected; empty note rejected; max 80
- [x] Direct contacts only, connected ones with fresh status; sorted online first
- [x] Status changes send immediately; heartbeat 3 min; stale at 7 min
- [x] seq rules respected; old seq ignored; heartbeat refreshes time only
- [x] Presence markers hidden from fork chat timeline
- [x] No fake online from connected/ready state
- [x] Original SimpleX users unaffected (they see raw marker text; accepted for now)
- [ ] Build reuses caches; unchanged inputs are not rebuilt (CI run pending)
- [x] No release or upload performed without explicit approval
```
