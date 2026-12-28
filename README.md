<p align="center">
  <img src="docs/images/doodlefolio-logo.svg" alt="DoodleFolio logo" width="140">
</p>

<h1 align="center">DoodleFolio</h1>

<p align="center"><b>Think. Write. Do.</b></p>

DoodleFolio is a pen-first daily planner for Android tablets. Your calendar, handwritten notes and handwritten task lists share one screen. It is made for everyday Android devices, and for TCL NXTPAPER tablets in particular.

It is free and open source under the [GNU General Public License v3.0](LICENSE), and it is based on [BooxDay](https://github.com/fortolano/booxday) by Flavio Ortolano.

## Why DoodleFolio

I always liked the idea of the reMarkable tablet, but it was far too expensive for me, and not as flexible as an Android tablet. Then I came across the TCL NXTPAPER at Costco for CAD $299. Its paper-like display and its pen brought it much closer to the reMarkable experience.

What it lacked was the right app. The closest I could find was BooxDay, and it was built for another platform. I'm a Digital Product Manager, so I treated it like any other product: I ported it and rebuilt it in a week. I now use it every day.

Every feature request is evaluated the same way: does it make the product better, or does it add waste and clutter?

## What DoodleFolio adds to BooxDay

- **Live ink on regular Android screens**, without BOOX's own pen hardware
- **Pen only mode** that ignores your hand and fingers while you write, but still lets fingers use the settings
- **True colors**: the marker keeps its color, and the app stays readable when the tablet is in dark mode
- **Highlighter pen** that keeps one shade where strokes overlap
- **Faster task editing**: edit the title and notes in place, with the app's own full-width keyboard and a date stamp
- **Task notes that sync** with Google Tasks
- **Handwriting to text** from a button on each task row
- **Share a task by email**, and export only the tasks you select, with or without details
- **Voice transcripts you can correct** before placing them, and text boxes you can drag with the pen or a finger
- **Lasso sharing** with a transparent background
- **Week view** that shows when events end

## Features

- Month calendar with the selected day's events and due tasks, and a week view
- Handwritten Memos pages for each day, with text boxes, images and linked files
- Handwritten Tasks pages: checkboxes, priorities, due dates, reminders, repeating tasks and subtasks
- Google Calendar, Outlook and CalDAV calendar sync (iCloud, Fastmail, Nextcloud and other servers), or a calendar kept only on the tablet
- Task Sync with Google Tasks, Microsoft To Do or a CalDAV server, off until you turn it on
- Search across memos, tasks and notes
- Export a page, a day or a week as a PDF, pictures or Markdown, or share it to another app
- Meeting recaps and prep, handwriting to calendar, and sharing into DoodleFolio from other apps
- Optional AI features (voice to event or task, handwriting to text, summaries, translation, task suggestions) on your own [OpenRouter](https://openrouter.ai) account

## Screenshots

| Memos | Tasks |
|---|---|
| ![Memos page](docs/images/memos.png) | ![Tasks page](docs/images/tasks.png) |
| **Task card** | **Toolbar menu** |
| ![Task card](docs/images/task-card.png) | ![Toolbar menu](docs/images/toolbar-menu.png) |

## Requirements

- An Android tablet running Android 10 or later, ideally with a pen. DoodleFolio is developed for and used on a TCL TAB A1 NXTPAPER with the T-Pen 2, on Android 16. Other tablets should work but have not been tested.
- For AI features: a free OpenRouter account. Connect it in Settings > AI Settings. The app has no AI key built in.

## Install

DoodleFolio is not on Google Play, so you install it from an APK file.

1. On the tablet, open the [latest release](../../releases/latest) and tap the `DoodleFolio-….apk` file under **Assets**.
2. Open the downloaded file. The first time, Android asks you to allow installs from your browser or Files app: turn on **Allow from this source**, then go back.
3. Tap **Install**. If Google Play Protect says it doesn't know the app, that is its usual message for apps from outside Google Play.

Good to know:

- **If you have BooxDay installed:** both apps use the same package name (`com.boox.day`), so they can't be installed side by side. Back up your data, then uninstall BooxDay first.
- **Updates:** from version 1.1.8-31, About > Check for Updates finds new releases here, and the app also checks once a day. It downloads the update, checks it is signed like the installed app, and asks Android to install it. Your data is kept. Earlier versions: download the newer version here and install it over the old one.
- **Download only from this page.** DoodleFolio is still new, so please report problems on the [Issues](../../issues) page.

## Build from source

Requirements: JDK 17 or 21 and the Android SDK (compile SDK 36). Android 16 unit tests require JDK 21 (Robolectric 4.16).

```bash
git clone --recurse-submodules https://github.com/andrewbarbour/doodlefolio.git
cd doodlefolio
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release builds are signed with a key you provide, either through the environment variables `STORE_FILE`, `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`, or through a `keystore.properties` file in the project root (it is ignored by git).

Calendar sync needs your own OAuth setup if you build and sign the app yourself: a Google Cloud OAuth client for Android (package `com.boox.day` and your signing certificate's SHA-1) with the Google Calendar and Google Tasks APIs enabled, and for Outlook an Azure app registration, whose client ID and redirect URI go in `app/src/main/res/raw/auth_config.json`.

## Support the developers

DoodleFolio is shared as is, with no support service. Bug reports and ideas are welcome on the [Issues](../../issues) page.

DoodleFolio would not exist without BooxDay, which a solo developer built with a great deal of time and care, then shared with everyone for free. Please support him if you are able. Your coffee goes directly to the developer of BooxDay.

[![Buy me a coffee](https://img.buymeacoffee.com/button-api/?text=Buy%20me%20a%20coffee&emoji=&slug=booxday&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff)](https://buymeacoffee.com/booxday)

It's never required, and DoodleFolio stays free for everyone.

## Privacy

Your memos, tasks and calendar are stored on the tablet. DoodleFolio has no server and sends nothing to its developer. It goes online to download Google's on-device handwriting model and for the features you turn on: calendar sync (Google, Microsoft or the calendar server you add), Task Sync (Google Tasks, Microsoft To Do or your CalDAV server), backup to your own Google Drive or OneDrive, and AI features (OpenRouter, on your own account).

## Credits

DoodleFolio is a modified version of [BooxDay](https://github.com/fortolano/booxday) by Flavio Ortolano, changed since December 2026. BooxDay began as a fork of [Notable](https://github.com/olup/notable) by olup and contributors. All three are licensed under GPL-3.0.

The code, the package name and the planning documents in `docs` still use the name BooxDay in places.

Third-party code shipped with the app:

- [boox-note-parser](https://github.com/hhornbacher/boox-note-parser) by hhornbacher (Apache-2.0), included as a git submodule in `native/boox-note-parser`. With the JNI wrapper in `native/boox-note-android-ffi` it is built into `app/src/main/jniLibs/arm64-v8a/libboox_note_android_ffi.so`, which reads BOOX Notes.
- The Onyx BOOX SDK (pen, device and base libraries, including `libneo_pen.so`) from Onyx International Inc., used for the e-ink pen and screen, as Notable does. It is not covered by this project's license.

DoodleFolio is an independent project. It is not affiliated with, endorsed by or sponsored by TCL, reMarkable AS, Onyx International Inc., Google LLC, Microsoft Corporation or Apple Inc. All trademarks belong to their respective owners.

## License

Copyright © 2026 Andrew Barbour.
Based on BooxDay, copyright © 2024–2026 Flavio Ortolano.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, version 3. It is distributed WITHOUT ANY WARRANTY. See [LICENSE](LICENSE) for the full terms.
