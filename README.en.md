<div align="center">

<img src="docs/assets/k-terminal-icon.svg" alt="K-Terminal official K_ icon" width="128" />

[![CI](https://img.shields.io/github/actions/workflow/status/simadeit/k-terminal/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/simadeit/k-terminal/actions/workflows/ci.yml) [![Release](https://img.shields.io/github/v/release/simadeit/k-terminal?style=flat-square&label=Release&color=0ea5e9)](https://github.com/simadeit/k-terminal/releases/latest) ![Rust](https://img.shields.io/badge/Rust-kterm--core-f97316?style=flat-square&logo=rust&logoColor=white) ![Android](https://img.shields.io/badge/Android-API%2024%2B-3ddc84?style=flat-square&logo=android&logoColor=white) [![License](https://img.shields.io/badge/License-Apache--2.0-22c55e?style=flat-square)](LICENSE) ![RAM](https://img.shields.io/badge/RAM-%3C45MB-6366f1?style=flat-square) ![Read-Only](https://img.shields.io/badge/Read--Only-No%20Orders-ef4444?style=flat-square)

**A lightweight, read-only market and macro desk monitor that brings old Android tablets back to the desk.**

English · [한국어](README.md)

[At a glance](#at-a-glance) · [Why this exists](#why-this-exists) · [Architecture](#architecture) · [Device benchmark](#on-device-benchmark) · [Quick start](#quick-start) · [Screenshots](#screenshots) · [Repository layout](#repository-layout) · [Roadmap](#current-scope-and-roadmap) · [Contributing](#contributing) · [License](#disclaimer-operating-boundary-and-license)

</div>

> [!NOTE]
> The current public release is **`v1.6.0`**. The app fetches public quotes on the device. It does not provide login, live-account orders, or trade execution.

---

## At a glance

| | Details |
|---|---|
| **Who it is for** | Korean retail investors who want to reuse an Android 7.0+ (API 24) tablet, and contributors who care about old hardware |
| **What it does** | Shows US and Korean markets, FX, macro, crypto, and headlines on a landscape desk display |
| **How you use it** | No command language. Korean name and choseong search, one-tap function keys, and Korean colors (up red / down blue) |
| **Implementation** | Rust core `kterm-core` plus a thin Android native UI (Kotlin / XML / RecyclerView / Canvas) |
| **Device bar** | `minSdk 24`, `arm64-v8a` + `armeabi-v7a`. The only permission is `INTERNET` |
| **Cost and accounts** | No login, ₩0 fixed cost. Watchlists, alerts, and position notes stay on the device |

---

## Why this exists

The goal is to turn a leftover Android 7 tablet (about 1.5–2.8 GB RAM) into a **dedicated quote and macro monitor**. You should not need a new tablet or a command language. A Korean user should be able to read the market in **about 10 seconds**.

- **Korean Bloomberg-like desk:** dense black console with amber accents; up is red and down is blue.
- **Korean symbol search:** ticker, Korean name, and choseong (`ㅅㅅ`).
- **One-line Korean guides** next to English metrics such as `PER`.
- **Landscape ambient mode:** locked landscape, keep-screen-on, night dimming, and 30-second refresh.
- **Trader lens:** price-level overlays on the chart, with Korean labels in the detail sheet.

The app stays focused on **watching the market**. It does not place live orders.

---

## Architecture

Rust owns fetching and calculation. Android is a thin native UI. Jetpack Compose and WebView are not used.

```mermaid
flowchart LR
    subgraph SRC["Public data"]
        NAVER["Naver Finance API<br/>fundamentals first"]
        YAHOO["Yahoo Finance<br/>quotes and charts · fallback"]
        UPBIT["Upbit<br/>KRW crypto"]
        RSS["News RSS"]
    end

    subgraph CORE["kterm-core · Rust"]
        HTTP["reqwest + rustls<br/>webpki root bundle<br/>bypasses expired Android 7 CAs"]
        ENG["Search · session · alerts<br/>benchmark · ECO markers<br/>Volume Profile engine"]
        JNI["JNI FFI<br/>arm64-v8a · armeabi-v7a"]
    end

    subgraph UI["android/ · API 24+"]
        MAIN["MainActivity<br/>4-pane · RecyclerView"]
        DETAIL["DetailActivity<br/>Canvas charts"]
    end

    NAVER --> HTTP
    YAHOO --> HTTP
    UPBIT --> HTTP
    RSS --> HTTP
    HTTP --> ENG --> JNI
    JNI --> MAIN
    JNI --> DETAIL
```

| Layer | Location | Role |
|---|---|---|
| Network | `src/providers/` | HTTPS via `reqwest` + `rustls-tls-webpki-roots`. The app ships a current root bundle so Android 7 does not depend on expired system CAs. |
| Fundamentals | `src/providers/fundamentals.rs` | Naver Finance first; Yahoo `quoteSummary` if the Naver payload is empty. |
| Quotes and charts | `src/providers/yahoo.rs`, `src/providers/upbit.rs` | Yahoo for equities, indices, and FX charts; Upbit for KRW crypto. |
| Engines | `src/search.rs`, `src/alerts.rs`, `src/benchmark.rs`, `src/eco_markers.rs`, `src/volume_profile.rs`, and related modules | Korean/choseong search, local alerts, benchmark overlay math, ECO markers, Volume Profile. |
| Bridge | `src/jni_bridge.rs` ↔ `CoreBridge.kt` | JSON strings between Rust and Kotlin. |
| UI | `android/app/src/main/java/com/kterminal/app/` | XML layouts, `RecyclerView`, Canvas charts, in-place updates on the hot path. |

The Volume Profile Android Canvas overlay, `VP` toggle, and left-side opaque `POC` label ship in `v1.6.0`.

---

## On-device benchmark

Verified on **`v1.6.0`**, Samsung Galaxy Tab S2 8.0 **`SM-T713`**, Android 7.0 (API 24). Results vary by device, build, and measurement conditions.

| Item | Result |
|---|---|
| `VP` toggle, 8 s | Janky frames `0 (0.00%)`, `95th/99th 16 ms`, Slow UI thread `0` |
| TOTAL PSS (`VP ON`) | `43.0 MB`. Under the 45 MB target |
| `lintDebug` | `NewApi` `0` |
| Kotlin warnings | `0` |

Example `adb` commands are in [Quick start](#developers-and-contributors-build-and-test).

---

## Quick start

### End users (about 10 seconds)

**[Download the latest APK (GitHub Releases)](https://github.com/simadeit/k-terminal/releases/latest)**

1. Download `k-terminal-v1.6.0.apk` from [Releases](https://github.com/simadeit/k-terminal/releases/latest) onto an Android 7.0+ device.
2. Allow **install unknown apps** (Settings → Security, or Settings → Apps → Special access).
3. Open the APK, install, and launch.

Check the APK SHA-256 checksum on the matching [Releases](https://github.com/simadeit/k-terminal/releases/latest) page release notes.

Example commands to hash the downloaded file:

```bash
# Linux
sha256sum k-terminal-v1.6.0.apk

# macOS
shasum -a 256 k-terminal-v1.6.0.apk
```

```powershell
# Windows PowerShell
Get-FileHash .\k-terminal-v1.6.0.apk -Algorithm SHA256
```

The printed hash should match the SHA-256 in the release notes.

<a id="developers-and-contributors-build-and-test"></a>

### Developers and contributors (build and test)

**Requirements:** Rust (`rustup`), Android SDK (API 24+), Android NDK (r27, API 24 toolchain)

```bash
git clone https://github.com/simadeit/k-terminal.git
cd k-terminal
```

The Rust crate (`kterm-core`) lives at the repository **root** (`Cargo.toml`, `src/`).

```bash
# Same checks as CI (repository root)
cargo test --locked
cargo clippy --locked --all-targets
bash .github/scripts/guard_pii.sh
bash .github/scripts/guard_remove_all_views.sh
```

Building an APK also needs the NDK targets and linker config:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi

# First time only. This local file is gitignored.
cp .cargo/config.toml.example .cargo/config.toml
# Replace <ANDROID_NDK_HOME> in .cargo/config.toml with your NDK path.
# Example: $HOME/Library/Android/sdk/ndk/27.1.12297006 (macOS)
#          $HOME/Android/Sdk/ndk/27.1.12297006 (Linux)
# On Linux the prebuilt folder is linux-x86_64, not darwin-x86_64.

cargo build --release --target aarch64-linux-android
cargo build --release --target armv7-linux-androideabi
mkdir -p android/app/src/main/jniLibs/arm64-v8a android/app/src/main/jniLibs/armeabi-v7a
cp target/aarch64-linux-android/release/libkterm_core.so android/app/src/main/jniLibs/arm64-v8a/
cp target/armv7-linux-androideabi/release/libkterm_core.so android/app/src/main/jniLibs/armeabi-v7a/

cd android
./gradlew lintDebug assembleDebug
```

With an older tablet connected over USB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk

adb shell dumpsys meminfo com.kterminal.app

adb shell dumpsys gfxinfo com.kterminal.app reset
# Use the app for about 12 seconds, then:
adb shell dumpsys gfxinfo com.kterminal.app
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for the contribution flow and technical rules.

---

## Screenshots

The screenshots in this repository are **v1.0.1**, captured in 1280×800 landscape. Later features such as benchmark overlay, ECO markers, trader lens, and the Volume Profile overlay may not appear in these images.

| Main 4-pane (`WEI` · `GP` · `FX` · `TOP`) | Korean themes (`RV`) + macro calendar (`ECO`) |
|---|---|
| ![Main board](docs/screenshots/01-board-v101.png) | ![Themes and macro calendar](docs/screenshots/02-eco-theme-v101.png) |

| Full-screen detail (`GP` candles · `DES` metrics · `CN` news) | `[?]` runnable cheat sheet |
|---|---|
| ![Detail screen](docs/screenshots/03-detail-v101.png) | ![Cheat sheet](docs/screenshots/04-help-cheatsheet-v101.png) |

### Main features

- **4-pane console (`MainActivity`):** `WEI` quotes, `GP` candles with moving averages and volume, `FX/MACRO`, `TOP` headlines.
- **Session badge and KRW conversion:** `PRE / REG / POST / CLOSED` in US Eastern time, plus a `[KRW]` toggle.
- **Local alerts (`ALRT`):** target price and sudden-move checks on device.
- **Themes (`RV`) and macro calendar (`ECO`):** Korean investor themes and FOMC / CPI / NFP / BOK D-Day.
- **Trader lens:** chart price levels, Korean metric labels, and an updated-at timestamp.
- **Manual position and signal strip:** average / target / stop lines, one-line P&L, RSI, moving averages, 52-week position.
- **Benchmark overlay (`v1.4.0`):** vs SPY / vs QQQ / vs KOSPI period returns.
- **ECO markers (`v1.4.0`):** FOMC, CPI, and earnings dates on 1M/3M charts.
- **Volume Profile (`v1.6.0`):** Android Canvas overlay, `VP` toggle, and a left-side opaque `POC` label.
- **No-browser fallback:** if no browser can open a source link, the app copies the URL and explains the next step.

---

## Repository layout

```text
k-terminal/
├── README.md · README.en.md     # Korean · English guides
├── CONTRIBUTING.md              # contribution flow and technical rules
├── LICENSE                      # Apache-2.0
├── Cargo.toml · Cargo.lock      # kterm-core at the repository root
├── .cargo/config.toml.example   # Android NDK linker example (copy locally)
│
├── src/                         # Rust core
│   ├── lib.rs
│   ├── jni_bridge.rs            #   Android JNI
│   ├── volume_profile.rs        #   Volume Profile engine
│   ├── benchmark.rs
│   ├── eco.rs · eco_markers.rs
│   ├── search.rs · alerts.rs
│   ├── presets.rs · themes.rs
│   ├── signals.rs · market.rs
│   ├── providers/               #   Yahoo · Upbit · Naver fundamentals · RSS
│   └── bin/kterm_cli.rs         #   host CLI
│
├── android/                     # API 24+ native app
│   ├── app/build.gradle.kts     #   minSdk 24, versionName 1.6.0
│   └── app/src/main/
│       ├── AndroidManifest.xml  #   INTERNET permission, landscape
│       ├── java/com/kterminal/app/
│       └── res/
│
├── docs/
│   ├── assets/k-terminal-icon.svg
│   ├── assets/k-terminal-icon-512.png
│   └── screenshots/             #   four v1.0.1 device captures
│
└── .github/
    ├── workflows/ci.yml
    ├── scripts/guard_pii.sh
    ├── scripts/guard_remove_all_views.sh
    ├── ISSUE_TEMPLATE/
    └── PULL_REQUEST_TEMPLATE.md
```

---

## Current scope and roadmap

| Scope | Item | Status |
|---|---|---|
| **Done (`v1.4.0` app)** | 4-pane console, Korean/choseong search, Korean colors, landscape desk, local alerts, themes and ECO | ✅ Implemented |
| | Trader lens, manual position, signal strip | ✅ Implemented |
| | Benchmark overlay, ECO chart markers | ✅ Implemented |
| **Done (`v1.6.0` app)** | Volume Profile Android Canvas overlay + `VP` toggle + left-side opaque `POC` label | ✅ Implemented |
| **Done (`main` core and CI)** | Volume Profile engine + JNI (`computeVolumeProfileJson`) | ✅ Implemented |
| | Least-privilege CI (`contents: read`), `cargo test --locked`, clippy, PII guard, `removeAllViews()` guard | ✅ Implemented |
| **Next** | More old-tablet device tests | 🗓️ Planned |
| | Community theme and calendar data contributions | 🗓️ Planned |

The roadmap is a plan, not a promise of dates or delivery.

Older README notes about multi-platform or cloud expansion (old iPad, desktop, remote push, and similar) are not in the current `main` tree. They will be listed here only if that work actually lands.

---

## Contributing

**Help bring old tablets back to the desk, and make the market readable in about 10 seconds.**

You do not need to be a specialist. Installing the app on an old device, or rewriting a confusing sentence, is a real contribution.

| If you are... | You can help by... |
|---|---|
| A Rust core developer | Improving `kterm-core` calculation, search, or providers, and adding tests that `cargo test --locked` can run |
| An Android developer for old devices (API 24+) | Improving the Kotlin/XML/RecyclerView/Canvas UI while keeping `minSdk 24` and staying off Compose and WebView |
| A UX or design contributor | Tightening landscape density, Korean copy, and up/down contrast on old tablets |
| An old-tablet device tester | Installing, refreshing, and measuring memory and frames, then filing a [bug report](.github/ISSUE_TEMPLATE/bug_report.md) |
| A docs or trader-lens contributor | Making install steps, Korean metric guides, and lens copy understandable on first read |

Start with the Fork → Branch → Test/Guard → PR flow in [CONTRIBUTING.md](CONTRIBUTING.md). Do not put personal data, live-account details, or device unique identifiers in public issues or pull requests.

---

## Disclaimer, operating boundary, and license

- This project is an **open-source tool for reading and monitoring market information**. It is not investment advice, a stock recommendation, or a live-account order or trading system.
- Quotes come from public web/API sources fetched on the user's device, so delay, gaps, and errors are possible. Investment decisions and responsibility stay with the user.
- The app declares only `android.permission.INTERNET`. The project does not run a server that collects personal data. Watchlists, alerts, and position notes stay on the device.
- Bloomberg® is a registered trademark of Bloomberg Finance L.P. This project is independent and unaffiliated.
- Licensed under the [Apache License 2.0](LICENSE).
