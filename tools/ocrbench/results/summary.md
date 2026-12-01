표의 값: strict CER / line CER (%, 낮을수록 좋음)

| 조건 | mlkit | tess_fast_raw | tess_fast_prep | tess_best_raw | tess_best_prep |
|---|---|---|---|---|---|
| 문서 · 깨끗한 스캔(고딕) | 0.3 / 0.3 | 1.6 / 1.6 | 1.6 / 1.6 | 1.8 / 1.8 | 1.8 / 1.8 |
| 문서 · 깨끗한 스캔(명조) | 0.8 / 0.8 | 2.5 / 2.5 | 0.8 / 0.8 | 1.3 / 1.3 | 1.1 / 1.1 |
| 촬영본 · 약함(바로 세움) | 0.1 / 0.1 | 1.8 / 1.8 | 2.0 / 2.0 | 0.9 / 0.9 | 0.8 / 0.8 |
| 촬영본 · 강함(바로 세움) | 0.4 / 0.4 | 78.7 / 63.7 | 2.8 / 2.8 | 79.2 / 65.8 | 1.4 / 1.4 |
| 촬영본 · 원근 왜곡(최악) | 0.5 / 0.5 | 2.8 / 2.8 | 8.9 / 8.9 | 3.3 / 3.3 | 8.8 / 8.8 |
| 문서 · 저해상도 100dpi | 0.3 / 0.3 | 1.9 / 1.9 | 2.3 / 2.3 | 0.4 / 0.4 | 1.5 / 1.5 |
| 영수증 · 깨끗한 스캔 | 1.3 / 1.3 | 2.5 / 2.5 | 4.2 / 4.2 | 0.4 / 0.4 | 0.0 / 0.0 |
| 영수증 · 촬영본 약함 | 1.3 / 1.3 | 1.3 / 1.3 | 0.8 / 0.8 | 3.0 / 3.0 | 0.4 / 0.4 |
| 영수증 · 촬영본 강함 | 1.3 / 1.3 | 70.8 / 72.0 | 3.4 / 3.4 | 76.7 / 79.2 | 3.0 / 3.0 |

이미지별 strict CER 범위(최소~최대, %)

- 문서 · 깨끗한 스캔(고딕): mlkit 0~1, tess_fast_raw 0~4, tess_fast_prep 0~4, tess_best_raw 1~3, tess_best_prep 1~3
- 문서 · 깨끗한 스캔(명조): mlkit 0~2, tess_fast_raw 1~4, tess_fast_prep 0~1, tess_best_raw 0~3, tess_best_prep 1~2
- 촬영본 · 약함(바로 세움): mlkit 0~1, tess_fast_raw 0~4, tess_fast_prep 0~5, tess_best_raw 0~3, tess_best_prep 0~2
- 촬영본 · 강함(바로 세움): mlkit 0~1, tess_fast_raw 40~108, tess_fast_prep 1~5, tess_best_raw 51~101, tess_best_prep 1~3
- 촬영본 · 원근 왜곡(최악): mlkit 0~2, tess_fast_raw 1~5, tess_fast_prep 4~14, tess_best_raw 1~6, tess_best_prep 6~12
- 문서 · 저해상도 100dpi: mlkit 0~1, tess_fast_raw 1~4, tess_fast_prep 1~6, tess_best_raw 0~1, tess_best_prep 0~4
- 영수증 · 깨끗한 스캔: mlkit 0~3, tess_fast_raw 0~8, tess_fast_prep 1~6, tess_best_raw 0~1, tess_best_prep 0~0
- 영수증 · 촬영본 약함: mlkit 0~2, tess_fast_raw 0~4, tess_fast_prep 0~1, tess_best_raw 0~7, tess_best_prep 0~1
- 영수증 · 촬영본 강함: mlkit 0~3, tess_fast_raw 56~91, tess_fast_prep 2~4, tess_best_raw 64~100, tess_best_prep 1~7

이미지당 처리 시간 중앙값(ms, 에뮬레이터 x86_64, 상대 비교용)

- mlkit: 547 ms (최대 716 ms)
- tess_fast_raw: 469 ms (최대 1783 ms)
- tess_fast_prep: 540 ms (최대 728 ms)
- tess_best_raw: 1795 ms (최대 7873 ms)
- tess_best_prep: 2051 ms (최대 3238 ms)
