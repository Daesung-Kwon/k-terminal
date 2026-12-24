# 기여 안내 / Contributing

K-Terminal에 관심을 가져 주셔서 감사합니다. 구형 Android 태블릿을 책상 위 시세 모니터로 쓰는 앱이라, **작은 수정과 실기기 확인**도 큰 도움이 됩니다.

영문 요약은 각 절 아래에 짧게 붙였습니다. 막히면 [이슈](https://github.com/simadeit/k-terminal/issues)로 물어봐 주세요.

Thank you for helping. Small fixes and old-device checks matter here. If you get stuck, open an [issue](https://github.com/simadeit/k-terminal/issues).

---

## 기여 절차 / Workflow

1. **Fork** — [simadeit/k-terminal](https://github.com/simadeit/k-terminal)을 본인 계정으로 Fork 합니다.
2. **Branch** — Fork한 저장소에서 `main` 기준으로 작업 브랜치를 만듭니다.
3. **Change** — 한 PR에는 한 가지 목적만 담습니다.
4. **Test / Guard** — 아래 로컬 검증을 실행합니다.
5. **PR** — `simadeit/k-terminal`의 `main`을 대상으로 Pull Request를 엽니다. 템플릿 체크리스트를 채워 주세요.

```bash
git clone https://github.com/<your-account>/k-terminal.git
cd k-terminal
git checkout -b docs/clarify-install
```

`<your-account>`는 본인 GitHub 계정 이름으로 바꿉니다.

---

## 핵심 기술 원칙 / Technical rules

기여가 구형 기기에서 계속 돌아가려면 아래를 지켜 주세요.

| 원칙 | 내용 |
|---|---|
| **API 24 유지** | `android/app/build.gradle.kts`의 `minSdk = 24`를 유지합니다. Android 7.0에서 없는 API는 쓰지 않습니다. |
| **네이티브 UI** | Kotlin, XML, `RecyclerView`, Canvas를 사용합니다. Jetpack Compose와 WebView는 추가하지 않습니다. |
| **핫패스 UI** | 시세 갱신·차트처럼 자주 다시 그리는 경로에서 `removeAllViews()`로 뷰를 통째로 지우지 않습니다. CI 가드가 신규 유입을 막습니다. |
| **조회 전용** | 실계좌 주문, 매매 실행, 브로커 로그인 기능은 받지 않습니다. |
| **최소 권한** | 매니페스트 권한은 현재 `INTERNET`만 있습니다. 권한을 늘리려면 PR에 이유를 적어 주세요. |
| **개인정보** | 추적 파일에 개인 메일, 실명, 로컬 홈 경로, 구 저장소 주소를 넣지 않습니다. 공개 시세 API 호스트는 기존 코드와 같이 사용할 수 있습니다. |
| **사실만 기록** | README와 주석에는 저장소에 실제로 있는 파일·측정값만 적습니다. |

English: keep `minSdk 24`; stay on Kotlin/XML/RecyclerView/Canvas; do not add Compose or WebView; do not introduce hot-path `removeAllViews()`; do not add live-account order features; do not commit personal data.

---

## 로컬 검증 / Local checks

저장소 루트에서 실행합니다. GitHub Actions CI와 같은 명령입니다.

```bash
cargo test --locked
cargo clippy --locked --all-targets
bash .github/scripts/guard_pii.sh
bash .github/scripts/guard_remove_all_views.sh
```

CI는 추가로 Volume Profile 모듈만 rustfmt 검사합니다.

```bash
rustfmt --edition 2021 --check src/volume_profile.rs
```

Android UI를 바꿨다면 SDK/NDK가 있는 환경에서 이어서 확인합니다.

```bash
cd android
./gradlew lintDebug assembleDebug
```

구형 태블릿이 있으면 설치 후 메모리와 프레임을 봐 주세요.

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell dumpsys meminfo com.kterminal.app
adb shell dumpsys gfxinfo com.kterminal.app reset
adb shell dumpsys gfxinfo com.kterminal.app
```

APK를 직접 빌드하는 전체 순서는 [README.md](README.md#개발자기여자-빌드-및-테스트)에 있습니다.

---

## 커밋과 PR / Commits and pull requests

- 커밋 메시지는 **무엇을 왜 바꿨는지** 한두 문장으로 적습니다. 예: `docs: add contributor guide and issue templates`
- PR 제목도 같은 방식으로 씁니다.
- PR 본문에는 변경 요약, 검증 명령, API 24 영향 여부를 적어 주세요. [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md)가 열리면 그 칸을 채우면 됩니다.
- 버그는 [버그 신고 템플릿](.github/ISSUE_TEMPLATE/bug_report.md)에 기기 모델과 Android 버전을 적어 주세요.
- 기능 제안은 [기능 요청 템플릿](.github/ISSUE_TEMPLATE/feature_request.md)을 사용해 주세요.

공개 이슈·PR·스크린샷에는 계좌번호, 실명, 전화번호, 메일 주소, 기기 시리얼을 올리지 말아 주세요.

---

## 역할별 시작점 / Where to start

- **Rust:** `src/`의 계산·검색·프로바이더. 동작을 고정하는 단위 테스트를 함께 추가해 주세요.
- **Android API 24+:** `android/app/src/main/java/com/kterminal/app/`와 `res/layout/`.
- **UX/디자인:** 가로 거치 밀도, 한글 문구, 상승 빨강 / 하락 파랑 대비.
- **실기기 테스트:** Android 7 전후 태블릿에서 설치, 30초 갱신, 상세 화면 왕복.
- **문서·트레이더 렌즈:** 설치 안내, 지표 한글 가이드, 렌즈 문구.

라이선스는 [Apache-2.0](LICENSE)입니다. 기여한 코드도 같은 라이선스로 배포됩니다.
