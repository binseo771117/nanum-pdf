표의 값: strict CER / line CER (%, 낮을수록 좋음)

| 조건 | mlkit | tess_fast_raw | tess_fast_prep | tess_best_raw | tess_best_prep |
|---|---|---|---|---|---|
| 문서 · 깨끗한 스캔(고딕) | 0.3 / 0.3 | 3.5 / 3.5 | 3.5 / 3.5 | 3.3 / 3.3 | 3.3 / 3.3 |
| 문서 · 깨끗한 스캔(명조) | 0.8 / 0.8 | 3.6 / 3.6 | 3.4 / 3.4 | 3.1 / 3.1 | 3.6 / 3.6 |
| 촬영본 · 약함(바로 세움) | 0.1 / 0.1 | 3.1 / 3.1 | 3.6 / 3.6 | 2.9 / 2.9 | 3.1 / 3.1 |
| 촬영본 · 강함(바로 세움) | 0.4 / 0.4 | 73.9 / 60.0 | 3.8 / 3.8 | 91.4 / 68.0 | 3.5 / 3.5 |
| 촬영본 · 원근 왜곡(최악) | 0.5 / 0.5 | 4.6 / 4.6 | 9.9 / 9.9 | 4.0 / 4.0 | 8.6 / 8.6 |
| 문서 · 저해상도 100dpi | 0.3 / 0.3 | 3.0 / 3.0 | 3.4 / 3.4 | 2.6 / 2.6 | 3.1 / 3.1 |
| 영수증 · 깨끗한 스캔 | 1.3 / 1.3 | 2.1 / 2.1 | 3.0 / 3.0 | 2.1 / 2.1 | 1.3 / 1.3 |
| 영수증 · 촬영본 약함 | 1.3 / 1.3 | 7.2 / 7.2 | 3.8 / 3.8 | 4.2 / 4.2 | 1.7 / 1.7 |
| 영수증 · 촬영본 강함 | 1.3 / 1.3 | 71.2 / 73.3 | 7.6 / 7.6 | 72.5 / 74.6 | 3.4 / 3.4 |

이미지별 strict CER 범위(최소~최대, %)

- 문서 · 깨끗한 스캔(고딕): mlkit 0~1, tess_fast_raw 0~14, tess_fast_prep 0~14, tess_best_raw 0~13, tess_best_prep 0~13
- 문서 · 깨끗한 스캔(명조): mlkit 0~2, tess_fast_raw 1~15, tess_fast_prep 0~15, tess_best_raw 0~14, tess_best_prep 1~14
- 촬영본 · 약함(바로 세움): mlkit 0~1, tess_fast_raw 0~14, tess_fast_prep 0~16, tess_best_raw 0~12, tess_best_prep 0~13
- 촬영본 · 강함(바로 세움): mlkit 0~1, tess_fast_raw 40~101, tess_fast_prep 1~15, tess_best_raw 70~120, tess_best_prep 1~15
- 촬영본 · 원근 왜곡(최악): mlkit 0~2, tess_fast_raw 1~16, tess_fast_prep 4~21, tess_best_raw 1~14, tess_best_prep 3~20
- 문서 · 저해상도 100dpi: mlkit 0~1, tess_fast_raw 0~12, tess_fast_prep 0~14, tess_best_raw 0~12, tess_best_prep 0~12
- 영수증 · 깨끗한 스캔: mlkit 0~3, tess_fast_raw 0~3, tess_fast_prep 3~3, tess_best_raw 1~3, tess_best_prep 0~3
- 영수증 · 촬영본 약함: mlkit 0~2, tess_fast_raw 5~9, tess_fast_prep 3~4, tess_best_raw 1~7, tess_best_prep 0~3
- 영수증 · 촬영본 강함: mlkit 0~3, tess_fast_raw 57~91, tess_fast_prep 5~10, tess_best_raw 56~96, tess_best_prep 3~4

이미지당 처리 시간 중앙값(ms, 에뮬레이터 x86_64, 상대 비교용)

- mlkit: 576 ms (최대 753 ms)
- tess_fast_raw: 358 ms (최대 1203 ms)
- tess_fast_prep: 414 ms (최대 575 ms)
- tess_best_raw: 1241 ms (최대 4146 ms)
- tess_best_prep: 1310 ms (최대 1858 ms)
