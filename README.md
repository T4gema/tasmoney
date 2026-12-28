# Tasmoney – free, open source budget and net worth app

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

A personal budget, expense and net worth tracker for Android and iPhone. No account, no ads, no tracking: your data stays on your phone.

**[Download](#download)** · **[Website](https://t4gema.github.io/tasmoney/)** · **[Italiano](https://t4gema.github.io/tasmoney/it/)** · **[Ideas and questions](https://github.com/T4gema/tasmoney/discussions)**

<p align="center"><img src="docs/images/demo.gif" width="300" alt="Tasmoney: budget until payday, net worth chart, investments and payments to confirm"></p>

| Budget until payday | Net worth over time | Savings and investments |
| --- | --- | --- |
| ![Budget left until payday](docs/images/home.png) | ![Net worth chart](docs/images/net-worth.png) | ![Monthly savings and gains on ETFs and bonds](docs/images/investments.png) |

*Made-up data.*

> **Work in progress.** Code comments are in Italian; the app speaks English and Italian.

## Download

| Android 8 or later | iPhone, iOS 16 or later |
| --- | --- |
| **[Tasmoney-android.apk](https://github.com/T4gema/tasmoney/releases/latest/download/Tasmoney-android.apk)** | **[Tasmoney-iPhone-unsigned.ipa](https://github.com/T4gema/tasmoney/releases/latest/download/Tasmoney-iPhone-unsigned.ipa)** |

All versions and changes: [Releases](https://github.com/T4gema/tasmoney/releases). The app is free, but it is not on Google Play or the App Store yet, so it installs by hand. Save a backup in the app now and then.

### Install on Android with F-Droid

[F-Droid](https://f-droid.org) is a free app store for open source apps. Tasmoney has its own archive there, so you can install and update it from the phone.

1. Install F-Droid from [f-droid.org](https://f-droid.org).
2. On the phone, open **[this link](https://fdroid.link/#https://t4gema.github.io/tasmoney/fdroid/repo?fingerprint=14817557328D63EC6F9B0743629599A74C64E1F3889D5EDB4121C34265D320FE)**, or scan the code below, and add the archive in F-Droid.
3. Search for *Tasmoney* in F-Droid and install it. F-Droid tells you when there is a new version.

<img src="docs/images/fdroid-qr.png" width="180" alt="Code to add the Tasmoney archive to F-Droid">

To add it by hand, the address is `https://t4gema.github.io/tasmoney/fdroid/repo` and its fingerprint is:

`14817557328D63EC6F9B0743629599A74C64E1F3889D5EDB4121C34265D320FE`

F-Droid shows the label *Non-Free Assets* because the mascot drawings cannot be modified. All the code is free.

Already have Tasmoney? Save a backup first. The app is the same and has the same signature, so F-Droid updates it and keeps your data.

### Install the APK on Android

1. Open the APK link above on your phone, then open the downloaded file.
2. If Android asks, allow installing apps from your browser or file manager.
3. Later versions install over the old one and keep your data.

**"App blocked to protect your device"?** Google Play Protect blocks apps from outside the Play Store that ask for sensitive permissions. Tasmoney asks to read notifications, to find your payments. You can:

- **Use F-Droid**, as above. Play Protect treats app stores differently from files downloaded with a browser, but this can change from phone to phone.
- **Install it from a computer with a USB cable.** Turn on *Developer options > USB debugging* on the phone, then run `adb install Tasmoney-android.apk` ([adb](https://developer.android.com/tools/releases/platform-tools) is free from Google). This is how the app was tested on a Samsung phone without being blocked, but Google could change this.

Do not turn Play Protect off to install it.

The APK is signed with this certificate (SHA-256). Every update must have the same one:

`3ccca34424e394590d95d76a7920851b93ee307003a0168956c3df2186bd7d8a`

### Install on iPhone

Apple only lets you install apps that are signed. The IPA above is not, so you sign it yourself with your own Apple ID; it is free. You need a Mac or a Windows PC and a cable.

1. Install [Sideloadly](https://sideloadly.io) on the computer. On Windows it also needs iTunes and iCloud from Apple's website, not from the Microsoft Store.
2. Connect the iPhone, unlock it and tap *Trust this computer*.
3. Open Sideloadly, drop `Tasmoney-iPhone-unsigned.ipa` in it, type your Apple ID and press **Start**. Your Apple ID goes only to Apple; if you prefer, use a second Apple ID made for this.
4. On the iPhone: *Settings > General > VPN & Device Management*, tap your Apple ID and then *Trust*.
5. On iOS 16 or later, turn on *Settings > Privacy & Security > Developer Mode* and restart when asked.

With a free Apple ID the app stops opening after **7 days**: connect the iPhone and press Start again with the same Apple ID. Your data stays. With a paid developer account ($99 a year) it lasts one year.

On iPhone, Tasmoney reads payments from screenshots only: iOS does not let apps read notifications. The home screen widget is Android only.

## What it does

- **Budget until payday:** how much is left, how much per day, with fixed bills set aside.
- **"Can I afford it?":** type a price and see how your daily budget changes.
- **Accounts:** any number of them, income, transfers, monthly savings, savings accounts with daily interest.
- **Net worth:** ETFs, stocks, bonds and more, grouped as you like, with gains, target weights and charts.
- **Market prices:** instruments listed in Milan update by themselves, at least 15 minutes delayed.
- **Payments:** read from bank notifications (Android) or screenshots, on the device, always confirmed by you.
- **App lock:** fingerprint, face or phone code, if you want it.
- **Nothing slips through:** check an account against your bank balance, or read your bank statement (CSV or .xlsx): the app finds the payments that are missing. The file is read on the phone and not kept.
- **Interactive guide** on first launch, always available in Settings.
- **Eye button:** hides every amount already entered when someone is next to you. The mascot covers his eyes too.
- **Your files:** CSV export, JSON backup, import from an .xlsx spreadsheet.
- A Tasmanian devil who comments on your spending.

## Privacy

The internet is used only to download market prices. The app downloads the same public file for everyone, so the request does not reveal what you own.

## Build

You need JDK 21 and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`).

```sh
./gradlew :shared:jvmTest :composeApp:jvmTest   # tests, no phone needed
./gradlew :androidApp:assembleDebug             # Android app
```

For iPhone, open `iosApp/Budget.xcodeproj` with Xcode on an Apple silicon Mac. The widget and notification reading are Android only.

## Code

Kotlin Multiplatform with Compose Multiplatform and SQLDelight.

| Folder | Content |
| --- | --- |
| `shared` | Calculations, database, import and backup |
| `composeApp` | Screens, shared by Android and iPhone |
| `androidApp` | Android entry point, widget, notifications |
| `iosApp` | Xcode project |

## Data sources

Prices: © Euronext N.V., delayed. Instrument names: ESMA, FIRDS register. This is not financial advice.

Built with Kotlin, Compose Multiplatform, AndroidX and SQLDelight (Apache License 2.0). On Android, screenshots are read on the phone by [Tesseract](https://github.com/tesseract-ocr/tesseract), through [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android), with the `tessdata_fast` models (all Apache License 2.0). The Android app contains no proprietary libraries.

## In italiano

Tasmoney è un'app gratuita e open source per gestire budget, spese, conti, risparmio, ETF e patrimonio. Niente pubblicità né account: i dati restano sul telefono. L'app è in italiano e in inglese. [Pagina in italiano](https://t4gema.github.io/tasmoney/it/).

## License

[GPL-3.0](LICENSE) with [additional terms](ADDITIONAL-TERMS.md). In short:

- You can use, study, change and share the code. If you distribute a modified version, share its source under the same license.
- Keep the credit: **Based on Tasmoney by T4gema – https://github.com/T4gema/tasmoney**
- Use your own name and artwork: the Tasmoney name and the mascot are not included.

This summary is only a guide; the license files are what counts.
