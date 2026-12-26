# PapelSafe: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **planned, not built yet.** Written 2026-12-26. Build order: 1 of 8 (Ipon's utang feature is 3).

## 1. What it is

An Android app that keeps photos and PDFs of IDs and important papers, and warns before they expire.

**Main loop:** add a paper → set its expiry → get warned in time → renew it → the old copy moves to history.

**Why it is worth making:** Expiry comes first, not storage. Everything is encrypted, and nothing leaves the phone.

## 2. Decisions

"Chosen" = the user picked it. "Proposed" = a default the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | PapelSafe | Chosen |
| Icon | Paper with a clock, navy and amber (`design/icon.svg`) | Chosen |
| Themes | Light and true black dark, with one accent colour. Follows the phone, can be fixed in Settings | Chosen |
| Account | None. Data stays on the device | Chosen |
| Backup | Export and restore from a file | Chosen |
| Screens | All Android sizes: phones, foldables, tablets, portrait, landscape, split screen | Chosen |
| Updates | From inside the app | Chosen |
| Repo and release | Public `4cesu/PapelSafe`, APK on GitHub Releases | Chosen |
| Files | Photos and PDFs, several pages per document | Proposed |
| App lock | On by default, fingerprint, face or device PIN | Proposed |
| Backup password | Always required, because backups hold IDs | Proposed |
| Look | A, Road ahead (`design/DESIGN.md`) | Chosen |
| Always free | No ads, no tracking | Proposed |
| App ID | `io.github.x4cesu.papelsafe`. Cannot change after the first release | Proposed |
| Android version | 8.0 (API 26) and up | Proposed |
| Language | English | Proposed |
| Licence | None, same as Ipon | Proposed |

## 3. Rules

Each rule that can be tested gets a test.

1. Pages, document numbers and notes are encrypted with AES-256-GCM. The key is in Android Keystore.
2. The key is not tied to fingerprints, so adding a fingerprint never destroys the data.
3. Decrypted pages stay in memory. A temporary camera or share file is deleted as soon as possible and again on the next start.
4. Screenshots and the Recents preview are blocked.
5. Notifications say "A paper expires in 7 days" without its name, unless the user allows names.
6. Losing the phone without a backup means losing the documents. The app says so during setup.

## 4. Features in version 1

### 4.1 Documents
- Types: ID, passport, licence, insurance, warranty, contract, certificate, other.
- Name, owner, number, issue date, expiry date or "does not expire", note, and pages.
- Add from camera, photo picker or PDF. Search, and filter by type or owner.

### 4.2 Expiry
- Home sorts by what expires first: expired, soon, later.
- Default warnings at 90, 30 and 7 days before, and on the day. Can be changed per document.
- **Renew** saves the new date and pages, and keeps the old version in history.

### 4.3 Sharing
- Share one page or document only after a clear confirmation.
- Optional watermark such as "For bank application only, 26 Dec 2026" on the shared copy.

### 4.4 Backup and restore
- One file, `PapelSafe-2026-12-26.papelsafe`, with all data, pictures and settings. Saved with Android's file picker or shared.
- A password is required. The app says that a forgotten password cannot be recovered.
- Restore checks the whole file first, shows its date and contents, then replaces everything or nothing.
  A safety copy of the current data is made first.
- A backup from a newer app version is refused with a message to update.
- The app suggests a backup when the last one is over 30 days old. Can be turned off.

### 4.5 In-app updates
- Checks GitHub at most once every 12 hours, and from **Check for updates** in Settings.
- Shows what changed, with **Update** and **Later**. Downloads inside the app with a progress bar.
- Before installing, checks SHA-256, app ID, higher version and same signing key. A mismatch is deleted and explained.
- Android asks the user to confirm. Data is kept. The app works normally without internet.
- Must be in the very first release, or that version can never update itself.

### 4.6 Settings and screen sizes
- Theme, reminders where used, backup, updates, about, and **Delete all data** with confirmation.
- Phone: bottom bar. From 700 dp wide: side bar and two columns.
- Rotating, folding or resizing never loses what is being typed.

### 4.7 Ease of use, added during the build
- One-tap choices for common papers such as National ID, driver's license and PRC license.
- Copy a number with one tap. Papers grouped by owner, with owner names suggested while typing.
- A form with unsaved changes asks before it closes.
- **Bring that data back** undoes the last restore.
- App lock waits 10 minutes instead of 1 while the camera or a file picker is open, so a new picture is not lost.

## 5. Not in version 1

Text recognition, cloud sync, sharing between phones, password storage. Also accounts, cloud sync, ads, iOS and Play Store release.

## 6. How it is built

| Part | Choice |
|---|---|
| Language and screens | Kotlin, Jetpack Compose, Material 3 |
| Storage | Room for records, DataStore for settings |
| Reminders | AlarmManager with a restart receiver, where the app has reminders |
| Backup | Versioned JSON. Password: PBKDF2-HMAC-SHA256 and AES-256-GCM, adapted from Ipon |
| Updates | GitHub Releases and PackageInstaller, adapted from Ipon |
| Tests | JUnit, Robolectric, Compose UI tests |
| Versions | Same as MedChime: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose BOM 2025.10.01, SDK 36 |

**Data**

| Table | Holds |
|---|---|
| `document` | type, name, owner, encrypted number and note, issue date, expiry date, warning days, archived |
| `version` | document, issue date, expiry date, created time |
| `page` | version, order, encrypted file name, kind |

- Database upgrades use tested migrations. Never wipe data on update.
- Android's own cloud backup is off, so data does not leave the phone unnoticed.
- Backup files and anything from another app are size-limited and fully checked before use.

**Permissions:** notifications, run after restart, biometric, internet and install updates (both only for updates).

## 7. Releases and signing

- Tags like `v1.0.0`, file `PapelSafe-1.0.0.apk`. The version code goes up every release.
- Own signing key in a private folder outside the project, never in the repo. **If it is lost, installed
  copies can never update.** The user keeps two backups.
- The user approved publishing the repo and `v1.0.0` when the app is complete (2026-12-26).
- Commits use GitHub's private no-reply email.

## 8. Phases

Work in order. A phase is finished only when its "Done when" is true.

- [x] **Phase 0: Plan.** Name, icon and plan.
- [x] **Phase 1: Look.** Phone and tablet mock-ups, light and dark, three looks for the main screen.
      *Done when:* the user picks a look, and colours, fonts and spacing are in `design/DESIGN.md`.
- [x] **Phase 2: Setup.** Project, themes, navigation, tests, public repo with README, About text and topics.
      *Done when:* it opens on phone and tablet emulators in both themes.
- [x] **Phase 3: Encrypted storage and rules.**
      *Done when:* a test proves files and numbers on disk are unreadable, and expiry tests pass for leap days and month ends.
- [x] **Phase 4: Main screens.**
      *Done when:* a new user can add, view, search, renew and share a document.
- [x] **Phase 5: Warnings and app lock.**
      *Done when:* warnings arrive with the app closed and after a restart, and nothing is visible in Recents.
- [x] **Phase 6: Backup and updates.**
      *Done when:* a phone backup restores the same on a tablet, damaged files change nothing, an older
      version updates with data kept, and a wrong key or tampered file is refused.
- [x] **Phase 7: Polish and release.** Accessibility, large text, all sizes, code and security review.
      *Done when:* `v1.0.0` is on GitHub Releases with its APK, and the README has real screenshots.

## 9. Quality bar

- Tests before code for rules, backup and updates. At least 80% of that code covered.
- Checked on small phone, normal phone and tablet sizes, in light and dark.
- Tap targets at least 48 dp. Works at 200% text size and with TalkBack. Status never by colour alone.
- Errors in plain words. Nothing fails silently.
- No secrets or real personal data in the repo, tests or screenshots.
- One app at a time: one Gradle build and one emulator running, both stopped before the next app.

## 10. Needs the user

| When | What |
|---|---|
| Before release | Object to any "Proposed" row in section 2 |
| After release | Copy the signing key folder to two safe places, and try the app on a real phone |
