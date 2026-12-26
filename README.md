# PapelSafe

Keeps your IDs and important papers encrypted on your phone, and reminds you before they expire. *Papel* is Filipino for paper.

**[Download the latest version](https://github.com/4cesu/PapelSafe/releases/latest)**

<p>
  <img src="design/screenshots/expiring.png" width="250" alt="A road with five papers, the closest expiry first">
  <img src="design/screenshots/paper.png" width="250" alt="A driver's license with its pictures, number and dates">
  <img src="design/screenshots/all-papers-dark.png" width="250" alt="The list of all papers in the dark theme">
</p>

*The people and papers in these pictures are made up.*

## What it does

**Know what expires next**
- Your papers on a road: the longer the gap, the more time you have
- Reminders 90, 30 and 7 days before, and on the day. You can change this for each paper
- **Renew** saves the new dates and pictures, and keeps the old version in the history

**Find it when you need it**
- Photos, gallery pictures and PDFs, up to 20 pages for each paper
- Search by name, owner or number, and see papers by family member
- Share a copy with a mark across it, such as "For bank application only"

**Yours only**
- No account, ads or tracking. Your papers stay on your device
- Pictures, numbers and notes are encrypted. Names, owners and dates are not, but other apps cannot read them
- App lock with fingerprint, face or device PIN. Screenshots are blocked
- Reminders hide the name of the paper unless you allow it
- Backup file with a password, for switching devices

Light and dark themes, for phones, foldables and tablets.

The app uses the internet only to check GitHub for new versions and download them.

## Install and update

1. On your Android phone or tablet, open the [latest release](https://github.com/4cesu/PapelSafe/releases/latest)
   and download the `.apk` file.
2. Open it. Android asks you to allow installing from your browser, because PapelSafe is not on the Play Store.
   Google Play Protect may say it has not seen the app before. Tap **Scan app** and continue when it finds nothing.
3. Later versions install from inside the app: tap **Update** when PapelSafe says one is ready.

Requires Android 8.0 or newer.

## Keep a backup

There is no cloud copy. **If your phone is lost, only a backup file can bring your papers back.**

Tap **More**, **Back up now**, choose a password, and keep the file somewhere other than your phone. On a new device,
install PapelSafe and choose **I have a backup**. A forgotten backup password cannot be recovered.

## Built with

Kotlin, Jetpack Compose, Material 3 and Room. See [plan.md](plan.md) for the full design.

## Build it yourself

Needs JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest assembleDebug
```
