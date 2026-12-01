# 배포 절차 (Google Play)

이 문서는 릴리스 빌드를 만들어 Play에 올리기까지의 순서를 적는다. 업로드 키와 비밀번호는 어떤 경우에도 저장소에 넣지 않는다(`.gitignore`에 `keystore.properties`, `*.jks`, `*.keystore`가 있다).

## 배포 전에 정해야 할 것

- **소스 코드 공개 위치.** 앱은 AGPL-3.0(MuPDF 포함)이라 배포하는 APK에 대응하는 소스 코드를 받는 사람이 얻을 수 있어야 한다. 공개 저장소는 https://github.com/binseo771117/nanum-pdf 이고 앱 정보 화면(`ui/AboutScreen.kt`의 `SOURCE_URL`)에 들어 있다. Play 스토어 설명에도 넣는다. 배포하는 버전마다 그 커밋에 `v0.1.0` 같은 태그를 달아 올린다.
- **업로드 키.** 직접 만들고 안전한 곳(저장소 밖, 백업 포함)에 보관한다. 잃어버리면 Play에 키 재설정을 요청해야 한다.

## 1. 업로드 키 만들기 (한 번만)

Android Studio의 JDK에 들어 있는 `keytool`을 쓴다. 비밀번호는 명령줄에 쓰지 말고 물어볼 때 입력한다.

```
"C:/Program Files/Android/Android Studio/jbr/bin/keytool" -genkeypair -v ^
  -keystore D:/키보관/pdftoolkit-upload.jks -alias upload ^
  -keyalg RSA -keysize 4096 -validity 10000
```

## 2. keystore.properties 만들기 (저장소 루트, 커밋 금지)

```
storeFile=D:/키보관/pdftoolkit-upload.jks
storePassword=(키 저장소 비밀번호)
keyAlias=upload
keyPassword=(키 비밀번호)
```

이 파일이 있으면 `app/build.gradle.kts`가 릴리스 빌드에 서명한다. 없으면 서명 없이 빌드된다.

## 3. 버전 올리기

`app/build.gradle.kts`의 `versionCode`(매번 1씩 올림)와 `versionName`(사람이 읽는 번호)을 바꾼다.

## 4. 릴리스 번들 만들기와 확인

```
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest   # 에뮬레이터·실기기 모두
./gradlew :app:bundleRelease
"$JAVA_HOME/bin/jarsigner" -verify app/build/outputs/bundle/release/app-release.aab   # jar verified 확인
```

릴리스는 R8로 코드를 줄인다. MuPDF·Tesseract4Android는 네이티브 코드가 Java 클래스를 이름으로 찾아서 `app/proguard-rules.pro`가 두 패키지를 통째로 남긴다. 라이브러리를 올리면 실제 기기에서 릴리스 빌드를 꼭 확인한다.

실제 기기 확인은 bundletool(Google 공식, https://github.com/google/bundletool)로 Play와 같은 분할 APK를 설치해서 한다.

```
java -jar bundletool.jar build-apks --connected-device --bundle=app/build/outputs/bundle/release/app-release.aab ^
  --output=device.apks --ks=D:/키보관/pdftoolkit-upload.jks --ks-key-alias=upload
java -jar bundletool.jar install-apks --apks=device.apks
java -jar bundletool.jar get-size total --apks=device.apks
```

릴리스 빌드에서 확인할 흐름은 PDF 열기, 검색, 펜·서명, 되돌리기, 스캔(모서리 자동 검출 → 종이 하얗게 → 글자 인식), 기존 PDF에 글자 층 넣기, 저장, 앱 정보 화면이다. 2026-12-01 기준 휴대폰별 내려받기 크기는 약 12~13.5MB였다.

## 5. Play Console

- **Play 앱 서명**을 사용한다. Google이 앱 서명 키를 보관하고 우리는 업로드 키만 가진다.
- **데이터 보안 양식**은 "데이터를 수집하거나 공유하지 않음"이다. 앱에 INTERNET 권한이 없고(`NoInternetPermissionTest`가 지킨다), 저장한 서명 등 앱 데이터는 백업·기기 이전에서 빠져 있다(`data_extraction_rules.xml`).
- **권한**은 요청하지 않는다(파일은 시스템 선택기, 카메라는 시스템 카메라 앱).
- 스토어 설명에 소스 코드 주소와 라이선스(AGPL-3.0)를 적는다.

## 출시 전 점검표

- [ ] 단위·계측 테스트 모두 통과(에뮬레이터와 실제 기기)
- [ ] 릴리스 번들 서명 확인(`jar verified`)
- [ ] 실제 기기에서 릴리스 빌드 주요 흐름 확인
- [ ] 앱 정보 화면의 라이선스 목록과 `THIRD_PARTY_NOTICES.md`가 일치
- [ ] 소스 코드 공개 위치를 앱 정보 화면·스토어 설명에 표시
- [ ] versionCode 올림
