표의 값: strict CER / line CER (%, 낮을수록 좋음)

| 조건 | mlkit | tess_mix_prep | tess_mix_raw |
|---|---|---|---|
| 문서 · 깨끗한 스캔(고딕) | 0.3 / 0.3 | 3.3 / 3.3 | 3.3 / 3.3 |
| 문서 · 깨끗한 스캔(명조) | 0.8 / 0.8 | 2.0 / 2.0 | 1.4 / 1.4 |
| 촬영본 · 약함(바로 세움) | 0.1 / 0.1 | 1.1 / 1.1 | 1.9 / 1.9 |
| 촬영본 · 강함(바로 세움) | 0.4 / 0.4 | 4.5 / 4.5 | 77.2 / 63.2 |
| 촬영본 · 원근 왜곡(최악) | 0.5 / 0.5 | 8.6 / 8.6 | 2.0 / 2.0 |
| 문서 · 저해상도 100dpi | 0.3 / 0.3 | 3.1 / 3.1 | 1.4 / 1.4 |
| 영수증 · 깨끗한 스캔 | 1.3 / 1.3 | 0.0 / 0.0 | 0.4 / 0.4 |
| 영수증 · 촬영본 약함 | 1.3 / 1.3 | 1.7 / 1.7 | 1.3 / 1.3 |
| 영수증 · 촬영본 강함 | 1.3 / 1.3 | 3.8 / 3.8 | 75.4 / 79.2 |

이미지별 strict CER 범위(최소~최대, %)

- 문서 · 깨끗한 스캔(고딕): mlkit 0~1, tess_mix_prep 1~7, tess_mix_raw 1~7
- 문서 · 깨끗한 스캔(명조): mlkit 0~2, tess_mix_prep 1~4, tess_mix_raw 0~3
- 촬영본 · 약함(바로 세움): mlkit 0~1, tess_mix_prep 0~3, tess_mix_raw 1~4
- 촬영본 · 강함(바로 세움): mlkit 0~1, tess_mix_prep 2~11, tess_mix_raw 46~106
- 촬영본 · 원근 왜곡(최악): mlkit 0~2, tess_mix_prep 6~11, tess_mix_raw 1~4
- 문서 · 저해상도 100dpi: mlkit 0~1, tess_mix_prep 1~7, tess_mix_raw 0~7
- 영수증 · 깨끗한 스캔: mlkit 0~3, tess_mix_prep 0~0, tess_mix_raw 0~1
- 영수증 · 촬영본 약함: mlkit 0~2, tess_mix_prep 0~5, tess_mix_raw 0~2
- 영수증 · 촬영본 강함: mlkit 0~3, tess_mix_prep 2~7, tess_mix_raw 60~99

이미지당 처리 시간 중앙값(ms, 에뮬레이터 x86_64, 상대 비교용)

- mlkit: 524 ms (최대 839 ms)
- tess_mix_prep: 1434 ms (최대 1949 ms)
- tess_mix_raw: 1276 ms (최대 4883 ms)
