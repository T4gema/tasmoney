# Tasmoney – free, open source budget and net worth app

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

A personal budget, expense and net worth tracker for Android and iPhone. No account, no ads, no tracking: your data stays on your phone.

**[Website](https://t4gema.github.io/tasmoney/)** · **[Italiano](https://t4gema.github.io/tasmoney/it/)**

| Budget until payday | Net worth over time | Savings and investments |
| --- | --- | --- |
| ![Budget left until payday](docs/images/home.png) | ![Net worth chart](docs/images/net-worth.png) | ![Monthly savings and gains on ETFs and bonds](docs/images/investments.png) |

*Made-up data.*

> **Work in progress.** The app is not on Google Play or the App Store yet, so for now you build it from source. Code comments are in Italian; the app speaks English and Italian.

## What it does

- **Budget until payday:** how much is left, how much per day, with fixed bills set aside.
- **"Can I afford it?":** type a price and see how your daily budget changes.
- **Accounts:** any number of them, income, transfers, monthly savings, savings accounts with daily interest.
- **Net worth:** ETFs, stocks, bonds and more, grouped as you like, with gains, target weights and charts.
- **Market prices:** instruments listed in Milan update by themselves, at least 15 minutes delayed.
- **Payments:** read from bank notifications (Android) or screenshots, on the device, always confirmed by you.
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

## In italiano

Tasmoney è un'app gratuita e open source per gestire budget, spese, conti, risparmio, ETF e patrimonio. Niente pubblicità né account: i dati restano sul telefono. L'app è in italiano e in inglese. [Pagina in italiano](https://t4gema.github.io/tasmoney/it/).

## License

[GPL-3.0](LICENSE) with [additional terms](ADDITIONAL-TERMS.md). In short:

- You can use, study, change and share the code. If you distribute a modified version, share its source under the same license.
- Keep the credit: **Based on Tasmoney by T4gema – https://github.com/T4gema/tasmoney**
- Use your own name and artwork: the Tasmoney name and the mascot are not included.

This summary is only a guide; the license files are what counts.
