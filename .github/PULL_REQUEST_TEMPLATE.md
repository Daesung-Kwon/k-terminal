## 변경 요약 / Summary

## 변경 이유 / Motivation

## 검증 / Verification
- [ ] `cargo test --locked` 통과 / passes
- [ ] `cargo clippy --locked --all-targets` 통과 / passes
- [ ] `bash .github/scripts/guard_pii.sh` 통과 / passes
- [ ] `bash .github/scripts/guard_remove_all_views.sh` 통과 / passes
- [ ] Android 변경 시 `./gradlew lintDebug assembleDebug` 확인 / checked when Android files changed

## 체크리스트 / Checklist
- [ ] `minSdk 24` (Android 7.0) 호환을 유지합니다 / keeps Android 7.0 (API 24) compatibility
- [ ] Jetpack Compose와 WebView를 추가하지 않았습니다 / does not add Jetpack Compose or WebView
- [ ] 핫패스에 `removeAllViews()`를 새로 넣지 않았습니다 / does not add hot-path `removeAllViews()`
- [ ] 실계좌 주문·매매 실행 기능을 넣지 않았습니다 / does not add live-account orders or trade execution
- [ ] 개인정보, 실계좌 정보, 로컬 홈 경로, 구 저장소 주소를 넣지 않았습니다 / no personal data, live-account details, local home paths, or legacy repository URLs
- [ ] README·주석의 파일 경로와 숫자는 저장소와 측정 사실에 맞습니다 / documented paths and numbers match the repository and measurements
