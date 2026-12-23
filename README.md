<p align="center"><img src="docs/assets/k-terminal-icon-512.png" alt="K-Terminal K_ 공식 아이콘" width="128" /></p>

# K-Terminal (K-터미널)

> **서랍 속 구형 안드로이드 태블릿(Android 7+, 1.5~2GB RAM)을 책상 위 전용 '한국형 블룸버그 터미널'로 되살리는 초경량 Rust 네이티브 앱**
>
> *A lightweight Korean-tailored Bloomberg-style market & macro desk monitor powered by a shared Rust core (`kterm-core`) and a thin Android API 24+ native UI — running under 67 MB RAM.*

---

## 📥 10초 설치하기 (Android 7+ APK 다운로드)

**[➡️ 최신 APK 다운로드 (GitHub Releases)](https://github.com/simadeit/k-terminal/releases/latest)**

1. 위 링크에서 최신 APK 파일을 안드로이드 기기(Android 7.0 이상)로 다운로드합니다.
2. 설치 화면에서 **출처를 알 수 없는 앱 설치 허용**을 켭니다 (설정 → 보안 또는 앱 → 특별한 접근).
3. 다운로드한 APK를 눌러 **실행**하면 설치가 끝납니다.

---

## 🎯 프로젝트 목적 (Purpose)

서랍 속에 방치된 구형 안드로이드 태블릿을 **책상 위 전용 시세·거시경제 모니터**로 되살려, 누구나 비용과 학습 장벽 없이 미국·한국 증시, 환율, 거시경제, 실시간 속보를 한눈에 조망하게 만드는 프로젝트입니다.

---

## 🧭 4대 핵심 가치 (Core Values)

1. **구형 기기 최우선 경량성 (Old-Hardware First)**
   - WebView·무거운 UI 프레임워크를 배제하고, **Rust 코어(`reqwest` + `rustls` 최신 루트 인증서 번들로 Android 7 TLS 만료 우회)** + 얇은 Android 네이티브 UI(`RecyclerView` + 무할당 `Canvas`)로 설계했습니다.
   - 10회 연속 자동 갱신 후 유휴 **TOTAL PSS 66.96 MB** (뷰 재생성 0건, 실제 메모리 누수 0건), **APK 12.6 MB** (`arm64-v8a` + `armeabi-v7a`).
2. **10초 직관성 (Zero-Learning Bloomberg)**
   - 블룸버그 터미널 특유의 순흑(`#000000`)·앰버(`#F59E0B`) 4분할 고밀도 콘솔 감성은 그대로 지키되, 명령어를 외우지 않아도 **한글·초성 검색(`ㅅㅅ`), 원탭 펑션키(`F1~F6`), 한국식 등락색(`▲ 빨강 / ▼ 파랑`), `₩`·억/조 표기, `[?]` 실행형 치트시트**로 10초 안에 바로 쓸 수 있습니다.
3. **관전 본질 집중 (Ambient Monitor, Not a Casino)**
   - 실계좌 매매 버튼·커뮤니티 소음·자극적 호객 알림을 의도적으로 배제하고, 책상 위에서 차분하게 시장과 거시 흐름을 읽는 **상시 거치 전용 전광판** 본질에 집중합니다.
4. **단일 코어 확장성 (Write Once in Rust)**
   - 데이터 공급 계층(`MarketDataProvider` 트레이트)과 핵심 엔진을 `kterm-core`에 모아 두어, 향후 **구형 iPad · macOS/Windows 데스크톱 · 공식 실시간 피드**로 갈아엎지 않고 확장할 수 있습니다.

---

## 📸 실구현 화면 (v1.0.1 · 1280×800 가로 거치)

| 메인 4분할 Launchpad (`WEI` · `GP` · `FX` · `TOP`) | 한국 테마 6종(`RV`) + 거시 캘린더(`ECO` D-Day) |
|---|---|
| ![메인 보드](docs/screenshots/01-board-v101.png) | ![테마 및 거시 일정](docs/screenshots/02-eco-theme-v101.png) |

| 전체화면 상세 (`GP` 캔들차트 · `DES` 지표 · `CN` 뉴스) | 초보자 `[?]` 실행형 치트시트 (`HELP` 연동) |
|---|---|
| ![상세 화면](docs/screenshots/03-detail-v101.png) | ![치트시트](docs/screenshots/04-help-cheatsheet-v101.png) |

---

## ✨ v1.0.1 주요 기능 (고정비 ₩0 · 로그인 불필요)

- **블룸버그 4분할 콘솔 (`MainActivity`):** `1) WEI` 서학·국장 시세표(1탭 차트 연동 / 2탭 상세), `2) GP` 캔들+MA5/MA20+거래량 실시간 차트, `3) FX/MACRO` 2×5 글로벌 거시·코인 매트릭스, `4) TOP` 실시간 속보 뉴스 와이어(최신순 정렬).
- **서학개미 핵심 맥락:** 미국 동부시간(서머타임 자동 계산) 기준 `PRE / REG / POST / CLOSED` 장 상태 배지 + 상단 **`[KRW]` 1탭 원화 환산**.
- **로컬 목표가·급변 경보 (`ALRT`):** 서버 없이 기기 내 30초 폴링 데이터로 목표가·급변율(`±3%`/`±5%`) 판정(15분 쿨다운) + 상단 1줄 앰버 경보 배너.
- **한국 투자자 테마 6종 (`RV`) & 거시 일정 (`ECO`):** AI 반도체·미 빅테크·2차전지·방산/조선·가상자산·배당/ETF 테마 필터 및 FOMC·CPI·NFP·금통위 KST D-Day 캘린더.
- **상시 거치 보호 & 초보자 안내:** `30초 자동 갱신`, `화면유지`, `야간감광`, 백그라운드 진입 시 폴링 즉시 중단, 오프라인 직전 시세 유지, 첫 실행 3줄 퀵카드 & `[?]` 실행형 예시 칩 치트시트.

---

## ✨ v1.4.0 주요 기능

- **트레이더 렌즈:** 차트 프리셋(가격 레벨 수평선) 오버레이 + 상세 시트(지표 한글 병기, updated_at 업데이트 시각 표시)
- **수동 포지션 · 시그널 스트립:** 내 포지션 평단·목표·손절 수평선과 손익 1줄, RSI · 이평 · 52주 위치 시그널 스트립
- **벤치마크 비교:** 기간 바 우측 vs SPY / vs QQQ / vs 코스피 1탭 토글로 기간 시작점 기준 수익률(%) 2선 비교 + 상대 성과 칩
- **ECO 마커:** 1M/3M 차트에 FOMC · CPI · 선택 종목 실적 발표일을 세로 점선과 미니 라벨로 표시
- **브라우저 미설치 폴백:** 원문 링크를 열 브라우저가 없으면 링크를 클립보드에 복사하고 다음 행동을 안내

## 🏗️ 아키텍처 & 기술 스택

```text
kterm-core (Rust · 저장소 루트: Cargo.toml, src/)
├── MarketDataProvider trait (FreePublicProvider: Yahoo v8 · Upbit · Naver · RSS)
├── reqwest + rustls-tls-webpki-roots (Android 7 구형 CA 우회)
├── 한글·초성 검색 / 미국 장 상태(EST·EDT) / KRW 환산 / ALRT 엔진 / RV 테마 / ECO D-Day
└── JNI Bridge (arm64-v8a + armeabi-v7a)

android/ (Kotlin · API 24+ · XML · RecyclerView · Zero-Allocation Canvas)
├── MainActivity (4분할 BLP Launchpad · 인플레이스 뷰 풀)
└── DetailActivity (GP + DES + CN 전체화면)
```

---


## 🗺️ 단계별 확장 로드맵 (Open-Core Roadmap)

- [x] **Phase 1 · v1.0 (Open Source · 고정비 ₩0)**
  - Rust 코어(`kterm-core`) + Android 7+(API 24+) 블룸버그 4분할 네이티브 앱 완성
  - 프리/애프터 장 상태, `KRW` 1탭 환산, 로컬 `ALRT`, 한국 테마 6종(`RV`), 정적 거시 캘린더(`ECO`), 초보자 퀵카드/`[?]` 치트시트
  - 구형 기기 성능 QA 통과 (유휴 PSS 66.96MB, `NewApi` 0건, 32비트 ARM 지원)
- [ ] **Phase 2 · v1.5 (Multi-Platform & Community)**
  - `UniFFI` 전환으로 동일 `kterm-core` 기반 **구형 iPad(iOS)** 및 **macOS/Windows 세컨드 모니터 앱** 확장
  - 커뮤니티 기반 한국 테마·거시경제 캘린더 JSON PR 기여 체계
  - GitHub Actions 기반 자동 Release APK 빌드
- [ ] **Phase 3 · v2.0 (Optional Pro Cloud · Open-Core)**
  - 공유 캐시 서버(Rust `axum`) 기반 **AI 1줄 급등락 요약** 및 모닝/클로징 브리핑
  - 원격 푸시 알림(FCM), 멀티 기기 관심종목·알람 동기화
  - 공식 상업용 실시간 시세 피드 연동 (원하는 사용자만 선택 이용)

---

## ⚠️ 면책 고지 (Disclaimer)

- 본 프로젝트는 **개인 학습 및 시장 정보 모니터링 목적의 오픈소스 도구**이며, 투자 자문·종목 추천·실계좌 주문/매매 실행 기능을 제공하지 않습니다.
- v1.0은 공개 웹/API 데이터를 사용자 기기에서 직접 조회하므로 시세 지연, 누락, 오차가 발생할 수 있습니다. 모든 투자 판단과 책임은 사용자 본인에게 있습니다.
- Bloomberg®는 Bloomberg Finance L.P.의 등록 상표이며, 본 프로젝트는 Bloomberg와 무관한 독립 오픈소스 프로젝트입니다.

---

## 📄 라이선스 (License)

[Apache License 2.0](LICENSE)

---

## 🛠️ 개발자 안내 · 소스 빌드 (Developer Build)

### 사전 요구사항
- Rust (`rustup`, targets: `aarch64-linux-android`, `armv7-linux-androideabi`)
  ```bash
  rustup target add aarch64-linux-android armv7-linux-androideabi
  ```
- Android SDK (API 24+ 지원) & Android NDK (r27 기준, API 24 툴체인)

### 빌드 명령
Rust 코어 크레이트(`kterm-core`)는 저장소 **루트**에 있습니다(`Cargo.toml`, `src/`).

```bash
# 0. (최초 1회) NDK 링커 경로 설정 — 로컬 전용 파일이라 git에 포함되지 않습니다
cp .cargo/config.toml.example .cargo/config.toml
#    .cargo/config.toml 안의 <ANDROID_NDK_HOME> 을 본인 NDK 경로로 바꿉니다.
#    예) $HOME/Library/Android/sdk/ndk/27.1.12297006 (macOS) · $HOME/Android/Sdk/ndk/27.1.12297006 (Linux)
#    Linux에서는 prebuilt 폴더명이 darwin-x86_64 대신 linux-x86_64 입니다.

# 1. Rust 코어 테스트 (저장소 루트)
cargo test

# 2. Android JNI 네이티브 라이브러리 빌드 (arm64 + 32비트 ARM)
cargo build --release --target aarch64-linux-android
cargo build --release --target armv7-linux-androideabi
mkdir -p android/app/src/main/jniLibs/arm64-v8a android/app/src/main/jniLibs/armeabi-v7a
cp target/aarch64-linux-android/release/libkterm_core.so android/app/src/main/jniLibs/arm64-v8a/
cp target/armv7-linux-androideabi/release/libkterm_core.so android/app/src/main/jniLibs/armeabi-v7a/

# 3. Android Debug APK 빌드 & 정적 점검
cd android && ./gradlew assembleDebug lintDebug

# 4. 구형 태블릿 USB 연결 후 설치
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
