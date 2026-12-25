<div align="center">

<img src="docs/assets/k-terminal-icon.svg" alt="K-Terminal K_ 공식 아이콘" width="128" />

[![CI](https://img.shields.io/github/actions/workflow/status/simadeit/k-terminal/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/simadeit/k-terminal/actions/workflows/ci.yml) [![Release](https://img.shields.io/github/v/release/simadeit/k-terminal?style=flat-square&label=Release&color=0ea5e9)](https://github.com/simadeit/k-terminal/releases/latest) ![Rust](https://img.shields.io/badge/Rust-kterm--core-f97316?style=flat-square&logo=rust&logoColor=white) ![Android](https://img.shields.io/badge/Android-API%2024%2B-3ddc84?style=flat-square&logo=android&logoColor=white) [![License](https://img.shields.io/badge/License-Apache--2.0-22c55e?style=flat-square)](LICENSE) ![RAM](https://img.shields.io/badge/RAM-%3C45MB-6366f1?style=flat-square) ![Read-Only](https://img.shields.io/badge/Read--Only-No%20Orders-ef4444?style=flat-square)

**서랍 속 구형 안드로이드 태블릿을 책상 위 전용 시세·거시 모니터로 되살리는 초경량 조회 전용 앱**

[English](README.en.md) · 한국어

[한눈에 보기](#한눈에-보기) · [왜 만들었나](#왜-만들었나) · [아키텍처](#아키텍처) · [실기기 성능](#실기기-성능-실측) · [빠른 시작](#빠른-시작) · [화면](#화면-미리보기) · [저장소 구조](#저장소-구조) · [로드맵](#현재-범위와-로드맵) · [기여하기](#기여하기) · [라이선스](#면책운영-경계-및-라이선스)

</div>

> [!NOTE]
> 현재 공개 릴리스는 **`v1.6.0`** 입니다. 앱은 공개 시세를 기기에서 직접 조회하며, 로그인·실계좌 주문·매매 실행은 제공하지 않습니다.

---

<a id="한눈에-보기"></a>

## 한눈에 보기

| | 내용 |
|---|---|
| **누구를 위한 앱인가** | 서랍 속 Android 7.0+(API 24) 태블릿을 다시 쓰고 싶은 한국 개인 투자자, 그리고 구형 기기를 살리고 싶은 기여자 |
| **무엇을 하나** | 미국·한국 증시, 환율, 거시 지표, 코인, 속보를 가로 거치 화면에서 한눈에 보여 줍니다 |
| **어떻게 쓰나** | 명령어 없이 한글·초성 검색, 원탭 펑션키, 한국식 등락색(상승 빨강 / 하락 파랑)으로 바로 관전합니다 |
| **구현** | Rust 코어 `kterm-core` + 얇은 Android 네이티브 UI (Kotlin / XML / RecyclerView / Canvas) |
| **기기 조건** | `minSdk 24`, `arm64-v8a` + `armeabi-v7a`. 권한은 `INTERNET`만 사용합니다 |
| **비용·계정** | 로그인 없음, 고정비 ₩0. 관심종목·경보·포지션 메모는 기기 안에만 저장합니다 |

---

<a id="왜-만들었나"></a>

## 왜 만들었나

서랍 속에 남은 구형 안드로이드 7 태블릿(대략 1.5~2.8GB RAM)을 **책상 위 전용 시세·거시 모니터**로 되살리는 것이 목표입니다. 새 태블릿을 사지 않아도, 명령어를 외우지 않아도, 한국인 사용자가 **10초 만에** 시장을 읽을 수 있게 만들었습니다.

- **한국형 블룸버그 감성:** 순흑 배경과 앰버 포인트의 고밀도 콘솔을 유지하면서, 상승은 빨강·하락은 파랑으로 표시합니다.
- **한글 종목명 검색:** 티커뿐 아니라 한글 이름과 초성(`ㅅㅅ`)으로 종목을 찾습니다.
- **영문 지표 1줄 한글 가이드:** `PER` 같은 지표 옆에 짧은 한글 설명을 붙여, 숫자를 처음 보는 사람도 바로 읽게 합니다.
- **가로 거치 관전 모드:** 화면 방향을 가로로 고정하고, 화면 유지·야간 감광·30초 자동 갱신으로 책상 위 전광판처럼 씁니다.
- **트레이더 렌즈:** 차트 위에 가격 레벨을 겹쳐 보고, 상세 시트에서 지표를 한글로 확인합니다.

실계좌 매매 버튼과 자극적인 호객 알림은 넣지 않았습니다. 이 앱은 **조회와 관전**에 집중합니다.

---

<a id="아키텍처"></a>

## 아키텍처

데이터 조회·계산은 Rust 코어가 맡고, Android 쪽은 화면만 그리는 얇은 네이티브 UI입니다. Jetpack Compose와 WebView는 사용하지 않습니다.

```mermaid
flowchart LR
    subgraph SRC["공개 데이터"]
        NAVER["네이버 금융 API<br/>펀더멘털 1순위"]
        YAHOO["Yahoo Finance<br/>시세·차트 · 폴백"]
        UPBIT["Upbit<br/>원화 코인"]
        RSS["뉴스 RSS"]
    end

    subgraph CORE["kterm-core · Rust"]
        HTTP["reqwest + rustls<br/>webpki 루트 인증서 번들<br/>Android 7 TLS 만료 우회"]
        ENG["검색 · 장 상태 · 경보<br/>벤치마크 · ECO 마커<br/>Volume Profile 계산"]
        JNI["JNI FFI<br/>arm64-v8a · armeabi-v7a"]
    end

    subgraph UI["android/ · API 24+"]
        MAIN["MainActivity<br/>4분할 · RecyclerView"]
        DETAIL["DetailActivity<br/>Canvas 차트"]
    end

    NAVER --> HTTP
    YAHOO --> HTTP
    UPBIT --> HTTP
    RSS --> HTTP
    HTTP --> ENG --> JNI
    JNI --> MAIN
    JNI --> DETAIL
```

| 계층 | 위치 | 역할 |
|---|---|---|
| 네트워크 | `src/providers/` | `reqwest` + `rustls-tls-webpki-roots`로 HTTPS를 처리합니다. 구형 Android 7의 만료된 시스템 CA에 기대지 않고, 최신 루트 인증서 번들을 앱에 포함합니다. |
| 펀더멘털 | `src/providers/fundamentals.rs` | 네이버 금융 API를 1순위로 조회하고, 비어 있으면 Yahoo `quoteSummary`로 폴백합니다. |
| 시세·차트 | `src/providers/yahoo.rs`, `src/providers/upbit.rs` | 주식·지수·환율 차트는 Yahoo, 원화 코인은 Upbit에서 가져옵니다. |
| 계산 엔진 | `src/search.rs`, `src/alerts.rs`, `src/benchmark.rs`, `src/eco_markers.rs`, `src/volume_profile.rs` 등 | 한글·초성 검색, 로컬 경보, 벤치마크 겹쳐보기, ECO 마커, 매물대(Volume Profile) 계산을 담당합니다. |
| 연결 | `src/jni_bridge.rs` ↔ `CoreBridge.kt` | JSON 문자열로 Rust와 Kotlin을 연결합니다. |
| 화면 | `android/app/src/main/java/com/kterminal/app/` | XML 레이아웃, `RecyclerView`, Canvas 차트. 핫패스에서 뷰를 통째로 다시 만들지 않도록 인플레이스 갱신을 유지합니다. |

매물대(Volume Profile) Android Canvas 오버레이, `VP` 토글, 좌측 불투명 `POC` 라벨은 `v1.6.0`에 포함됩니다.

---

<a id="실기기-성능-실측"></a>

## 실기기 성능 실측

아래 수치는 **`v1.6.0`**, Samsung Galaxy Tab S2 8.0 **`SM-T713`**, Android 7.0 (API 24)에서 검증한 값입니다. 기기·빌드·측정 시점에 따라 달라질 수 있습니다.

| 항목 | 결과 |
|---|---|
| `VP` 토글 8초 | Janky frames `0건 (0.00%)`, `95th/99th 16ms`, Slow UI thread `0` |
| TOTAL PSS (`VP ON`) | `43.0 MB`. 목표 45 MB 이하 통과 |
| `lintDebug` | `NewApi` `0건` |
| Kotlin 경고 | `0건` |

측정에 사용한 명령 예시는 [빠른 시작](#개발자기여자-빌드-및-테스트)에 있습니다.

---

<a id="빠른-시작"></a>

## 빠른 시작

### 일반 사용자 (10초 APK 설치)

**[최신 APK 다운로드 (GitHub Releases)](https://github.com/simadeit/k-terminal/releases/latest)**

1. [Releases](https://github.com/simadeit/k-terminal/releases/latest)에서 `k-terminal-v1.6.0.apk`를 Android 7.0 이상 기기로 내려받습니다.
2. 설치 화면에서 **출처를 알 수 없는 앱 허용**을 켭니다. (설정 → 보안, 또는 설정 → 앱 → 특별한 접근)
3. 받은 APK를 눌러 설치한 뒤 실행합니다.

APK SHA-256 체크섬은 [Releases](https://github.com/simadeit/k-terminal/releases/latest) 페이지의 해당 릴리스 노트에서 확인합니다.

내려받은 파일의 해시를 계산하는 예시입니다.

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

출력된 해시가 릴리스 노트의 SHA-256과 같으면 파일이 릴리스와 일치합니다.

<a id="개발자기여자-빌드-및-테스트"></a>

### 개발자·기여자 (빌드 및 테스트)

**요구 사항:** Rust (`rustup`), Android SDK (API 24+), Android NDK (r27, API 24 툴체인)

```bash
git clone https://github.com/simadeit/k-terminal.git
cd k-terminal
```

Rust 코어 크레이트(`kterm-core`)는 저장소 **루트**에 있습니다 (`Cargo.toml`, `src/`).

```bash
# CI와 같은 검증 (저장소 루트)
cargo test --locked
cargo clippy --locked --all-targets
bash .github/scripts/guard_pii.sh
bash .github/scripts/guard_remove_all_views.sh
```

Android APK를 만들 때는 NDK 타깃과 링커 설정이 필요합니다.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi

# 최초 1회: 로컬 전용 파일이라 git에 포함되지 않습니다
cp .cargo/config.toml.example .cargo/config.toml
# .cargo/config.toml 안의 <ANDROID_NDK_HOME> 을 본인 NDK 경로로 바꿉니다.
# 예) $HOME/Library/Android/sdk/ndk/27.1.12297006 (macOS)
#     $HOME/Android/Sdk/ndk/27.1.12297006 (Linux)
# Linux에서는 prebuilt 폴더명이 darwin-x86_64 대신 linux-x86_64 입니다.

cargo build --release --target aarch64-linux-android
cargo build --release --target armv7-linux-androideabi
mkdir -p android/app/src/main/jniLibs/arm64-v8a android/app/src/main/jniLibs/armeabi-v7a
cp target/aarch64-linux-android/release/libkterm_core.so android/app/src/main/jniLibs/arm64-v8a/
cp target/armv7-linux-androideabi/release/libkterm_core.so android/app/src/main/jniLibs/armeabi-v7a/

cd android
./gradlew lintDebug assembleDebug
```

구형 태블릿을 USB로 연결한 뒤:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 메모리
adb shell dumpsys meminfo com.kterminal.app

# 프레임. 측정 전에 카운터를 비웁니다
adb shell dumpsys gfxinfo com.kterminal.app reset
# 앱을 12초 정도 조작한 뒤
adb shell dumpsys gfxinfo com.kterminal.app
```

기여 절차와 지켜야 할 원칙은 [CONTRIBUTING.md](CONTRIBUTING.md)를 참고하세요.

---

<a id="화면-미리보기"></a>

## 화면 미리보기

저장소의 스크린샷은 **v1.0.1**, 1280×800 가로 거치 화면입니다. 이후 버전의 벤치마크 겹쳐보기·ECO 마커·트레이더 렌즈·매물대 오버레이는 이 이미지에 없을 수 있습니다.

| 메인 4분할 (`WEI` · `GP` · `FX` · `TOP`) | 한국 테마 6종(`RV`) + 거시 캘린더(`ECO`) |
|---|---|
| ![메인 보드](docs/screenshots/01-board-v101.png) | ![테마 및 거시 일정](docs/screenshots/02-eco-theme-v101.png) |

| 전체화면 상세 (`GP` 캔들 · `DES` 지표 · `CN` 뉴스) | `[?]` 실행형 치트시트 |
|---|---|
| ![상세 화면](docs/screenshots/03-detail-v101.png) | ![치트시트](docs/screenshots/04-help-cheatsheet-v101.png) |

### 주요 기능

- **4분할 콘솔 (`MainActivity`):** `WEI` 시세표, `GP` 캔들+이동평균+거래량, `FX/MACRO` 거시·코인, `TOP` 속보.
- **장 상태와 원화 환산:** 미국 동부시간 기준 `PRE / REG / POST / CLOSED` 배지, `[KRW]` 1탭 원화 환산.
- **로컬 경보 (`ALRT`):** 목표가·급변율을 기기 안에서 판정합니다.
- **테마 (`RV`)와 거시 일정 (`ECO`):** 한국 투자자 테마 필터와 FOMC·CPI·NFP·금통위 D-Day.
- **트레이더 렌즈:** 차트 가격 레벨 오버레이, 상세 시트의 한글 지표와 업데이트 시각.
- **수동 포지션 · 시그널 스트립:** 평단·목표·손절 수평선과 손익 1줄, RSI · 이평 · 52주 위치.
- **벤치마크 비교 (`v1.4.0`):** vs SPY / vs QQQ / vs 코스피 기간 수익률 비교.
- **ECO 마커 (`v1.4.0`):** 1M/3M 차트에 FOMC · CPI · 실적 발표일을 표시합니다.
- **매물대 (`v1.6.0`):** Android Canvas 오버레이, `VP` 토글, 좌측 불투명 `POC` 라벨.
- **브라우저 미설치 폴백:** 원문 링크를 열 브라우저가 없으면 링크를 클립보드에 복사하고 다음 행동을 안내합니다.

---

<a id="저장소-구조"></a>

## 저장소 구조

```text
k-terminal/
├── README.md · README.en.md     # 한국어 · 영문 안내
├── CONTRIBUTING.md              # 기여 절차와 기술 원칙
├── LICENSE                      # Apache-2.0
├── Cargo.toml · Cargo.lock      # kterm-core (저장소 루트)
├── .cargo/config.toml.example   # Android NDK 링커 예시 (로컬에서 복사)
│
├── src/                         # Rust 코어
│   ├── lib.rs                   #   모듈 루트
│   ├── jni_bridge.rs            #   Android JNI
│   ├── volume_profile.rs        #   매물대 계산 엔진
│   ├── benchmark.rs             #   벤치마크 겹쳐보기
│   ├── eco.rs · eco_markers.rs  #   거시 일정 · 차트 마커
│   ├── search.rs · alerts.rs    #   한글·초성 검색 · 로컬 경보
│   ├── presets.rs · themes.rs   #   보드 프리셋 · 테마 · 렌즈 한글화
│   ├── signals.rs · market.rs   #   시그널 · 미국 장 상태
│   ├── providers/               #   Yahoo · Upbit · 네이버 펀더멘털 · RSS
│   └── bin/kterm_cli.rs         #   호스트용 CLI
│
├── android/                     # API 24+ 네이티브 앱
│   ├── app/build.gradle.kts     #   minSdk 24, versionName 1.6.0
│   └── app/src/main/
│       ├── AndroidManifest.xml  #   INTERNET 권한, 가로 거치
│       ├── java/com/kterminal/app/
│       └── res/                 #   XML 레이아웃 · 런처 아이콘
│
├── docs/
│   ├── assets/k-terminal-icon.svg
│   ├── assets/k-terminal-icon-512.png
│   └── screenshots/             #   v1.0.1 실기기 화면 4장
│
└── .github/
    ├── workflows/ci.yml         #   cargo test · clippy · 가드
    ├── scripts/guard_pii.sh
    ├── scripts/guard_remove_all_views.sh
    ├── ISSUE_TEMPLATE/
    └── PULL_REQUEST_TEMPLATE.md
```

---

<a id="현재-범위와-로드맵"></a>

## 현재 범위와 로드맵

| 구분 | 항목 | 상태 |
|---|---|---|
| **완료 (`v1.4.0` 앱)** | 4분할 콘솔, 한글·초성 검색, 한국식 등락색, 가로 거치, 로컬 경보, 테마·ECO | ✅ 구현 |
| | 트레이더 렌즈, 수동 포지션, 시그널 스트립 | ✅ 구현 |
| | 벤치마크 겹쳐보기, ECO 차트 마커 | ✅ 구현 |
| **완료 (`v1.6.0` 앱)** | 매물대(Volume Profile) Android Canvas 오버레이 + `VP` 토글 + 좌측 불투명 `POC` 라벨 | ✅ 구현 |
| **완료 (`main` 코어·CI)** | Volume Profile 계산 엔진 + JNI (`computeVolumeProfileJson`) | ✅ 구현 |
| | 최소 권한 CI (`contents: read`), `cargo test --locked`, clippy, PII 가드, `removeAllViews()` 가드 | ✅ 구현 |
| **다음 단계** | 추가 구형 태블릿 실기기 테스트 | 🗓️ 예정 |
| | 커뮤니티 테마·캘린더 데이터 기여 | 🗓️ 예정 |

로드맵은 계획이며, 날짜나 제공을 약속하지 않습니다.

예전에 README에 적어 두었던 멀티 플랫폼·클라우드 확장(구형 iPad, 데스크톱, 원격 푸시 등)은 현재 `main` 코드에 들어 있지 않습니다. 착수하게 되면 이 표에 사실대로 반영합니다.

---

<a id="기여하기"></a>

## 기여하기

**구형 태블릿을 다시 살리고, 누구나 10초 만에 시장을 읽게 만드는 일에 함께해 주세요.**

코드를 잘 몰라도 괜찮습니다. 오래된 기기에서 직접 켜 보는 일과, 막히는 문장을 고쳐 주는 일도 큰 도움이 됩니다.

| 이런 분이라면 | 이렇게 도와주실 수 있습니다 |
|---|---|
| Rust 코어 개발자 | `kterm-core` 계산·검색·프로바이더 개선, `cargo test --locked`로 재현 가능한 테스트 추가 |
| Android 구형 기기(API 24+) 개발자 | Kotlin/XML/RecyclerView/Canvas UI 개선. `minSdk 24` 유지, Compose·WebView 없이 작업 |
| UX/디자인 기여자 | 가로 거치 화면의 밀도, 한글 문구, 등락색·대비를 구형 태블릿에서 읽기 쉽게 다듬기 |
| 구형 태블릿 실기기 테스터 | Android 7 전후 기기에서 설치·갱신·메모리·프레임을 확인하고 [버그 신고](.github/ISSUE_TEMPLATE/bug_report.md) |
| 문서·트레이더 렌즈 기여자 | 설치 안내, 지표 한글 가이드, 렌즈 문구를 처음 보는 사람도 이해하게 정리 |

첫 기여는 [CONTRIBUTING.md](CONTRIBUTING.md)의 Fork → Branch → Test/Guard → PR 순서를 따르면 됩니다. 공개 이슈와 PR에는 개인정보, 실계좌 정보, 기기 고유 식별자를 올리지 말아 주세요.

---

<a id="면책운영-경계-및-라이선스"></a>

## 면책·운영 경계 및 라이선스

- 이 프로젝트는 **시장 정보 조회·모니터링용 오픈소스 도구**입니다. 투자 자문, 종목 추천, 실계좌 주문·매매 실행 기능을 제공하지 않습니다.
- 공개 웹/API 데이터를 사용자 기기에서 직접 조회하므로 시세 지연, 누락, 오차가 있을 수 있습니다. 투자 판단과 책임은 사용자 본인에게 있습니다.
- 앱 권한은 `android.permission.INTERNET`만 선언합니다. 프로젝트가 외부에서 개인정보를 수집하는 서버를 운영하지 않으며, 관심종목·경보·포지션 메모는 기기 안에 저장됩니다.
- Bloomberg®는 Bloomberg Finance L.P.의 등록 상표이며, 이 프로젝트는 Bloomberg와 무관한 독립 오픈소스입니다.
- 라이선스는 [Apache License 2.0](LICENSE)입니다.
