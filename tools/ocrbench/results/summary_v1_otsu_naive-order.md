표의 값: strict CER / line CER (%, 낮을수록 좋음)

| 조건 | mlkit | tess_fast_raw | tess_fast_prep | tess_best_raw | tess_best_prep |
|---|---|---|---|---|---|
| 문서 · 깨끗한 스캔(고딕) | 0.3 / 0.3 | 1.6 / 1.6 | 1.6 / 1.6 | 1.8 / 1.8 | 1.8 / 1.8 |
| 문서 · 깨끗한 스캔(명조) | 0.8 / 0.8 | 2.5 / 2.5 | 2.5 / 2.5 | 1.3 / 1.3 | 1.3 / 1.3 |
| 촬영본 · 약함(바로 세움) | 0.1 / 0.1 | 1.8 / 1.8 | 1.8 / 1.8 | 0.9 / 0.9 | 0.8 / 0.8 |
| 촬영본 · 강함(바로 세움) | 0.4 / 0.4 | 78.7 / 63.7 | 119.9 / 57.9 | 79.2 / 65.8 | 112.4 / 64.4 |
| 촬영본 · 원근 왜곡(최악) | 0.5 / 0.5 | 2.8 / 2.8 | 3.0 / 3.0 | 3.3 / 3.3 | 2.0 / 2.0 |
| 문서 · 저해상도 100dpi | 0.3 / 0.3 | 1.9 / 1.9 | 2.8 / 2.8 | 0.4 / 0.4 | 1.5 / 1.5 |
| 영수증 · 깨끗한 스캔 | 5.1 / 28.0 | 2.5 / 2.5 | 0.4 / 0.4 | 0.4 / 0.4 | 0.8 / 0.8 |
| 영수증 · 촬영본 약함 | 1.3 / 28.4 | 1.3 / 1.3 | 1.7 / 1.7 | 3.0 / 3.0 | 0.0 / 0.0 |
| 영수증 · 촬영본 강함 | 23.3 / 28.0 | 70.8 / 72.0 | 165.3 / 80.5 | 76.7 / 79.2 | 142.8 / 89.0 |

이미지별 strict CER 범위(최소~최대, %)

- 문서 · 깨끗한 스캔(고딕): mlkit 0~1, tess_fast_raw 0~4, tess_fast_prep 0~4, tess_best_raw 1~3, tess_best_prep 1~3
- 문서 · 깨끗한 스캔(명조): mlkit 0~2, tess_fast_raw 1~4, tess_fast_prep 1~4, tess_best_raw 0~3, tess_best_prep 0~3
- 촬영본 · 약함(바로 세움): mlkit 0~1, tess_fast_raw 0~4, tess_fast_prep 1~3, tess_best_raw 0~3, tess_best_prep 0~2
- 촬영본 · 강함(바로 세움): mlkit 0~1, tess_fast_raw 40~108, tess_fast_prep 54~209, tess_best_raw 51~101, tess_best_prep 64~183
- 촬영본 · 원근 왜곡(최악): mlkit 0~2, tess_fast_raw 1~5, tess_fast_prep 1~7, tess_best_raw 1~6, tess_best_prep 0~6
- 문서 · 저해상도 100dpi: mlkit 0~1, tess_fast_raw 1~4, tess_fast_prep 1~6, tess_best_raw 0~1, tess_best_prep 0~4
- 영수증 · 깨끗한 스캔: mlkit 3~7, tess_fast_raw 0~8, tess_fast_prep 0~1, tess_best_raw 0~1, tess_best_prep 0~1
- 영수증 · 촬영본 약함: mlkit 0~2, tess_fast_raw 0~4, tess_fast_prep 0~4, tess_best_raw 0~7, tess_best_prep 0~0
- 영수증 · 촬영본 강함: mlkit 16~33, tess_fast_raw 56~91, tess_fast_prep 140~193, tess_best_raw 64~100, tess_best_prep 123~158

이미지당 처리 시간 중앙값(ms, 에뮬레이터 x86_64, 상대 비교용)

- mlkit: 567 ms (최대 771 ms)
- tess_fast_raw: 480 ms (최대 1775 ms)
- tess_fast_prep: 567 ms (최대 2565 ms)
- tess_best_raw: 1954 ms (최대 7565 ms)
- tess_best_prep: 2485 ms (최대 10610 ms)
