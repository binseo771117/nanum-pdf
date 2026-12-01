# 나눔 PDF

앱이 스스로 문서를 휴대폰 밖으로 보내지 않는 Android PDF 앱이에요. 광고도, 인앱결제도 없어요.

- **인터넷 권한이 없어요.** 앱 매니페스트에 `INTERNET` 권한이 없어서 앱이 문서·사진·서명을 스스로 보낼 수 없어요. 테스트(`NoInternetPermissionTest`)가 이것을 확인해요.
- **공유는 직접 고른 앱으로만 가요.** 공유 버튼을 누르면 안드로이드 공유 창이 뜨고, 사용자가 고른 앱(메일·메신저 등)에 그 파일 하나만 넘겨요.
- **원본은 그대로예요.** 편집한 결과는 언제나 새 파일로 저장해요.

## 할 수 있는 일

| 분야 | 기능 |
|---|---|
| 열기와 보기 | PDF 열기, 두 손가락 확대(최대 3배), 글자 찾기 |
| 쪽 편집 | 회전·이동·삭제·추출, 다른 PDF 뒤에 붙이기, 되돌리기(20단계) |
| 쓰기와 서명 | 손가락 펜, 손글씨 서명 그려 넣기 |
| 스캔 | 사진으로 PDF 만들기, 문서 모서리 자동 검출, 원근 보정, 그림자 지우기 |
| 글자 인식 | 한국어·영어 인식(Tesseract), 검색·복사되는 PDF 만들기, 기존 PDF에 글자 층 넣기 |
| 파일 도구 | 압축, 비밀번호 걸기·해제, 이미지로 PDF 만들기 |
| 공유 | 지금 화면의 문서(저장 전 편집 포함)를 다른 앱으로 공유, 다른 앱의 공유 메뉴에서 PDF 받아 열기 |

## 빌드

Android Studio에 들어 있는 JDK 17 이상과 Android SDK(compileSdk 36)가 필요해요. 최소 지원 버전은 Android 8.0(API 26)이에요.

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"   # Windows Git Bash 예시
./gradlew :app:assembleDebug                 # 디버그 APK
./gradlew :app:testDebugUnitTest             # 단위 테스트
./gradlew :app:connectedDebugAndroidTest     # 계측 테스트(에뮬레이터나 기기 연결 필요)
```

릴리스 빌드와 서명 방법은 [docs/release.md](docs/release.md)에 있어요.

## 폴더

- `app/` — 앱 소스와 테스트
- `tools/ocrbench/` — 글자 인식 엔진을 고를 때 쓴 독립 측정 도구(앱 빌드와 따로 빌드)
- `plan.md`, `checklist.md`, `context-notes.md` — 개발 계획, 진행 목록, 결정과 그 이유

## 라이선스

이 앱은 [GNU Affero General Public License v3.0](LICENSE)으로 배포해요. PDF 엔진으로 [MuPDF](https://mupdf.com)(AGPL-3.0)를 쓰기 때문이에요. 고친 앱을 배포하면 그 소스 코드도 같은 조건으로 공개해야 해요.

포함한 다른 오픈소스와 각 라이선스는 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)와 앱의 "앱 정보" 화면에서 볼 수 있어요.
