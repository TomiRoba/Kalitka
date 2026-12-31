<div align="center">

<img src="docs/logo.png" alt="Kalitka" width="128" />

# Kalitka

**An Android app blocker with a gatekeeper.**<br>
When the time for an app is up, the gate closes,<br>
and to get through you have to say why.

<a href="https://github.com/TomiRoba/Kalitka/releases/latest"><img alt="Get Kalitka for Android" height="56" src="docs/buttons/android.svg"></a>
<a href="https://t.me/TomiRoba"><img alt="Write on Telegram" height="56" src="docs/buttons/telegram.svg"></a>

[![release](https://img.shields.io/github/v/release/TomiRoba/Kalitka?style=flat&labelColor=1c1c1f&color=a9be94&label=release&logo=github&logoColor=a9be94)](https://github.com/TomiRoba/Kalitka/releases/latest)
[![downloads](https://img.shields.io/github/downloads/TomiRoba/Kalitka/total?style=flat&labelColor=1c1c1f&color=a9be94&label=downloads&logo=icloud&logoColor=a9be94)](https://github.com/TomiRoba/Kalitka/releases)
[![platform](https://img.shields.io/badge/platform-Android%2010%2B-a9be94?style=flat&labelColor=1c1c1f&logo=android&logoColor=a9be94)](https://github.com/TomiRoba/Kalitka/releases/latest)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-a9be94?style=flat&labelColor=1c1c1f&logo=kotlin&logoColor=a9be94)](https://github.com/TomiRoba/Kalitka)
[![license](https://img.shields.io/github/license/TomiRoba/Kalitka?style=flat&labelColor=1c1c1f&color=a9be94&label=license)](LICENSE)

---

![A candle for the time left, a pass, a refusal, a focus session and the themes](docs/cards.webp)

</div>

*Калитка: блокировщик приложений для Android. Когда время вышло, калитка закрывается, и чтобы пройти, нужно объяснить зачем. Интерфейс на русском и английском.*

## ✨ Features

- ⏳ **Limits**: a daily allowance of time or openings for one app or shared by several, on the days you choose.
- 🌙 **Closed hours**, including overnight.
- 🌿 **A day off**: one day a month without limits, planned at least a day ahead.
- 🎯 **Focus sessions**, regular or Pomodoro, and a quick one from the notification shade.
- 🚪 **A gatekeeper** who asks why you need the app, then gives a short pass or refuses.
- 📊 **Statistics**: today, any day of the past week, and a short summary on Sundays.
- 📱 **A widget** with the time on the phone today.
- 🕯️ **Six themes**, and a candle, an eclipse or water that shows the time left. The launcher icon follows the theme.
- ❄️ **Seasons** in the background: snow, petals and falling leaves.
- 🌍 English and Russian.
- ✋ No servers, no accounts, no ads, no telemetry.
- 📖 Free and open source.

## 🚪 The gatekeeper is not AI

It is [about 150 lines of Kotlin](app/src/main/java/io/github/tomiroba/kalitka/core/Gatekeeper.kt). It looks for familiar words in Russian and English and weighs them against how much time you ask for, how many passes you have had today, whether the reason is a repeat and how late it is. Every decision shows what it was made of.

It can be fooled. The point is the pause, and the daily cap on passes holds whatever you write.

## 📥 Install

1. Download the APK from [Releases](https://github.com/TomiRoba/kalitka/releases/latest) and open it. Android 10 or newer.
2. Allow **Usage access**, which counts time in apps.
3. Allow the **Accessibility** service, which notices when an app opens. If Android calls the setting restricted, open App info, tap the three dots and choose *Allow restricted settings*.
4. In Settings, allow installing updates. New versions then arrive from GitHub by themselves. On Android 12 and newer this normally needs no confirmation.

## 🔒 Privacy

- The accessibility service is declared without access to window content. It receives the name of the open app and cannot read the screen.
- Everything is stored on the phone only.
- The one network request goes to GitHub, to check for a new version. It can be turned off.

<details>
<summary><b>Build it yourself</b></summary>

JDK 21 and Android SDK 37.2:

```
./gradlew testDebugUnitTest assembleDebug
```

Releases are built by `tools/release.ps1`, which needs the signing key in `~/.android/kalitka.properties`. A fork needs its own key, `applicationId` and `REPO` in `app/build.gradle.kts`.

</details>

## 📜 License

[MIT](LICENSE)
