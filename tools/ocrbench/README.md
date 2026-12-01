# OCR 엔진 비교 측정 (ML Kit 한국어 vs Tesseract)

M5(스캔·OCR) 의존성 정책을 정하려고 만든 독립 측정 도구다. 본 앱 빌드와 섞이지 않는다.

## 다시 돌리는 법

```bash
# 1) 이미지 생성 (시스템 Python 3.11 + Pillow, numpy)
python data/generate.py src/androidTest/assets/images
# 2) Tesseract 학습 데이터 (kor, eng × fast, best)를 src/androidTest/assets/tessdata_{fast,best}/ 에 받는다
#    https://github.com/tesseract-ocr/tessdata_fast , tessdata_best
# 3) 빌드·설치·실행 (저장소 루트에서, 에뮬레이터 켠 상태)
./gradlew -p tools/ocrbench assembleDebug assembleDebugAndroidTest
adb install -r tools/ocrbench/build/outputs/apk/debug/ocrbench-debug.apk
adb install -r tools/ocrbench/build/outputs/apk/androidTest/debug/ocrbench-debug-androidTest.apk
adb shell am instrument -w -e class io.github.binseo771117.ocrbench.OcrBenchmark#run io.github.binseo771117.ocrbench.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/io.github.binseo771117.ocrbench/files/ocrbench out
# 4) 채점
python data/score.py out results/summary.md
```

## 조건

정답 텍스트 8개(문서 5, 영수증 3, `data/truth/`)를 맑은 고딕·바탕으로 300dpi 렌더한 뒤 변형했다.

| 조건 | 내용 |
|---|---|
| 깨끗한 스캔(고딕/명조) | 300dpi, 11pt, 변형 없음 |
| 촬영본 약함 | 잘라내고 바로 세운 사진 모사: 기울기 ±0.6°, 그림자 15%, 흐림 0.8, 200dpi, 노이즈 σ5, JPEG 85 |
| 촬영본 강함 | 기울기 ±1.5°, 그림자 35%, 흐림 1.5, 150dpi, 노이즈 σ12, JPEG 70 |
| 원근 왜곡(최악) | 자르지 않은 사다리꼴 사진 + 책상 배경, 그림자 25%, 180dpi |
| 저해상도 | 100dpi |
| 영수증 | 8pt, 품목·수량·금액 칸 배치. 스캔/약함/강함 |

## 엔진 설정

- ML Kit: `com.google.mlkit:text-recognition-korean:16.0.1`(모델 내장형). 같은 높이의 줄을 한 행으로 묶어 왼쪽부터 잇는다.
- Tesseract4Android 4.9.0, `kor+eng`, LSTM 전용, **PSM 6(단일 블록)**.
  - raw: 이미지 그대로.
  - prep: 회색조 + 폭 2000px 미만이면 확대 + 300dpi 힌트 + **Sauvola 지역 이진화**(`thresholding_method=2`).

## 결과 (2차 측정, `results/summary.md`)

값은 공백을 뺀 글자 오류율(CER, %). 낮을수록 좋다.

| 조건 | ML Kit | Tess fast prep | Tess best prep | Tess best raw |
|---|---|---|---|---|
| 깨끗한 스캔 고딕 | 0.3 | 1.6 | 1.8 | 1.8 |
| 깨끗한 스캔 명조 | 0.8 | 0.8 | 1.1 | 1.3 |
| 촬영본 약함 | 0.1 | 2.0 | 0.8 | 0.9 |
| 촬영본 강함 | 0.4 | 2.8 | 1.4 | 79.2 |
| 원근 왜곡(자르지 않음) | 0.5 | 8.9 | 8.8 | 3.3 |
| 저해상도 100dpi | 0.3 | 2.3 | 1.5 | 0.4 |
| 영수증 스캔 | 1.3 | 4.2 | 0.0 | 0.4 |
| 영수증 촬영 약함 | 1.3 | 0.8 | 0.4 | 3.0 |
| 영수증 촬영 강함 | 1.3 | 3.4 | 3.0 | 76.7 |

처리 시간 중앙값(에뮬레이터 x86_64, 상대 비교만): ML Kit 547ms, Tess fast prep 540ms, Tess best prep 2051ms.

## 측정 중 발견한 것

1. **Tesseract 자동 페이지 분할(PSM 3)은 깨끗한 한국어 문서도 조각낸다.** 기본값 그대로 붙이면 쓸 수 없다. PSM 4/6이면 깨끗한 스캔을 100% 가까이 읽는다.
2. **Tesseract 기본 이진화(Otsu)는 그림자에 무너진다.** 1차 측정에서 강한 촬영본 CER이 70~80%였다. Sauvola 지역 이진화로 1~3%가 됐다. 대신 자르지 않은 사진에서는 배경·종이 가장자리를 글자로 읽어 오히려 나빠진다(3% → 9%). 문서 영역 자르기와 함께 써야 한다.
3. **ML Kit은 조건 전반에서 가장 안정적이었다(모두 1.3% 이하).** 다만 영수증의 "생수"를 세 조건 모두에서 빠뜨렸다.
4. **언어 순서.** `eng+kor`는 한글 글자 사이에 공백을 끼운다. `kor+eng`를 쓴다.

## 인식률 밖의 사실

| 항목 | ML Kit 한국어 | Tesseract4Android |
|---|---|---|
| 추가 권한 | `INTERNET`, `ACCESS_NETWORK_STATE` (`com.google.android.datatransport` 의존성) | 없음 |
| 데이터 전송 | 입력 이미지·결과는 기기 안에서 처리, 성능·사용 지표는 Google로 전송(ML Kit 약관) | 없음 |
| 크기(arm64 1개 ABI, 압축 전) | 네이티브 11.1MB + 모델 2.35MB + Play 서비스 Java 라이브러리 | 네이티브 7.5MB + 학습 데이터(kor+eng fast 5.8MB / best 27.9MB, kor만 fast 1.7MB / best 12.5MB) |
| 16KB 페이지 정렬 | 맞음(0x4000) | 맞음(0x4000) |
| 라이선스 | 비공개(ML Kit 약관) | Apache 2.0 (AGPLv3와 호환) |

## 한계

- 합성 이미지다. 실제 휴대폰 사진(손떨림, 반사, 구겨짐, 다양한 글꼴·손글씨)은 더 어렵다.
- 조건당 이미지가 3~5장이라 1%p 안팎 차이는 의미 있게 구분하기 어렵다.
- 시간은 PC 에뮬레이터 기준이라 실제 폰과 다르다.

## 추가 측정: 학습 데이터 조합 (2026-11-30)

`-e lang kor`(영어 모델 없이), `-e variants mix`(한국어 best + 영어 fast)로 다시 돌렸다. 결과는 `results/summary_kor-only.md`, `results/summary_mix.md`.

| 조건 (prep) | kor+eng fast | kor+eng best | kor만 best | 한국어 best + 영어 fast |
|---|---|---|---|---|
| 깨끗한 스캔 고딕 | 1.6 | 1.8 | 3.3 | 3.3 |
| 촬영본 약함 | 2.0 | 0.8 | 3.1 | 1.1 |
| 촬영본 강함 | 2.8 | 1.4 | 3.5 | 4.5 |
| 영수증 촬영 강함 | 3.4 | 3.0 | 3.4 | 3.8 |
| 학습 데이터 크기 | 5.8MB | 27.9MB | 12.5MB | 16.6MB |

- 영어 모델을 빼면 숫자·라틴 문자·문장부호가 흔들려 전반적으로 약 3%로 나빠진다.
- best와 fast를 섞으면 둘 다보다 나쁜 조건이 생긴다. 같은 계열끼리 쓴다.
- ~~결정: kor+eng best~~ → 아래 "전체 페이지 측정" 결과로 **fast로 바꿨다.**

## 전체 페이지 측정과 페이지 분할 재점검 (2026-11-30)

앞의 측정 이미지는 8줄짜리라 속도와 페이지 분할을 실제 쪽 단위로 다시 쟀다. 결과는 `results/raw_layout_psm6/`, `results/raw_layout_psm3/`.

| 이미지 | ML Kit | Tess fast prep | Tess best prep |
|---|---|---|---|
| 꽉 찬 A4 45줄 (PSM 6) CER | 0.3% | 1.2% | 2.1% |
| 같은 페이지 처리 시간(에뮬레이터) | 3.0초 | 3.0초 | 13.8초 |
| 2단 문서 (PSM 6) 어절 일치율(순서 무관) | 96.4% | 96.4% | 98.0% |
| 2단 문서 (PSM 3) 어절 일치율 | 96.4% | 64.3% | 65.8% |

- **best는 쪽당 시간이 fast의 약 4.6배다.** 휴대폰은 에뮬레이터(데스크톱 CPU)보다 느리므로 best는 쪽당 수십 초가 걸릴 수 있다. 꽉 찬 쪽에서는 오히려 fast가 더 정확했다. 앞에서 본 "best가 오류 절반"은 조건당 3~5장이라 확정할 수 없는 차이였다.
- **결정: kor+eng fast.** 모델 계열은 상수 하나와 학습 데이터 폴더로 바꿀 수 있게 둔다.
- **PSM 3(자동 분할)은 300dpi 힌트를 줘도 깨끗한 짧은 문서를 망가뜨린다(CER 약 65%).** 사전 점검 결론이 맞았다.
- **PSM 6은 2단 문서를 두 단에 걸친 한 줄로 읽는다.** 글자 인식은 정확해서(어절 96~98%) 검색 가능한 PDF의 검색에는 문제없지만, 텍스트 복사 순서는 두 단이 섞인다. 다단 문서 읽기 순서는 v1 한계로 둔다. (2단 CER이 84%로 보이는 것은 이 순서 차이 때문이다.)
