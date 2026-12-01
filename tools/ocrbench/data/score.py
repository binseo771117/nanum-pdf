# OCR 측정 결과(엔진별 원문 출력)를 정답과 비교해 조건·엔진별 글자 오류율(CER)과 처리 시간을 집계하는 채점기
"""
사용법: python score.py <결과 폴더(timings.tsv와 *.txt)> [마크다운 출력 파일]

지표 (모두 NFKC 정규화 후 공백을 뺀 글자 기준):
- strict CER: 전체 출력과 전체 정답의 편집 거리 / 정답 글자 수. 읽는 순서가 다르면 오류로 잡힌다.
- line CER: 정답 각 줄을 출력의 가장 비슷한 줄과 맞춘 편집 거리의 합 / 정답 글자 수.
  읽는 순서 차이는 무시하지만, 줄이 쪼개져 나오면 불리하다.
조건별 값은 이미지별 평균이 아니라 (편집 거리 합 / 글자 수 합)이다.
"""
import re
import statistics
import sys
import unicodedata
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).parent
ENGINES = ["mlkit", "tess_fast_raw", "tess_fast_prep", "tess_best_raw", "tess_best_prep"]
CONDITIONS = ["scan_gothic", "scan_serif", "photo_mild", "photo_strong", "photo_perspective", "lowres_100dpi", "scan"]
LABELS = {
    "scan_gothic": "문서 · 깨끗한 스캔(고딕)",
    "scan_serif": "문서 · 깨끗한 스캔(명조)",
    "photo_mild": "촬영본 · 약함(바로 세움)",
    "photo_strong": "촬영본 · 강함(바로 세움)",
    "photo_perspective": "촬영본 · 원근 왜곡(최악)",
    "lowres_100dpi": "문서 · 저해상도 100dpi",
    "scan": "영수증 · 깨끗한 스캔",
}


def norm(s: str) -> str:
    s = unicodedata.normalize("NFKC", s)
    s = s.replace("~", "~").replace("–", "-").replace("—", "-")
    return re.sub(r"\s+", "", s)


def edit_distance(a: str, b: str) -> int:
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def line_edits(truth_lines, out_lines):
    outs = [norm(l) for l in out_lines if norm(l)]
    total = 0
    for t in truth_lines:
        nt = norm(t)
        if not nt:
            continue
        total += min([edit_distance(nt, o) for o in outs] or [len(nt)])
    return total


def main(result_dir, report_path=None):
    result_dir = Path(result_dir)
    timings = {}
    for row in (result_dir / "timings.tsv").read_text(encoding="utf-8").splitlines()[1:]:
        engine, image, ms = row.split("\t")
        timings[(engine, image.rsplit(".", 1)[0])] = int(ms)

    # (조건, 엔진) -> [ (strict 편집, line 편집, 글자 수, ms, 이미지) ]
    cells = defaultdict(list)
    for out in sorted(result_dir.glob("*__*__*.txt")):
        engine, cond, doc = out.stem.split("__")
        truth = (HERE / "truth" / f"{doc}.txt").read_text(encoding="utf-8").strip().split("\n")
        text = out.read_text(encoding="utf-8")
        nt = norm("".join(truth))
        strict = edit_distance(norm(text), nt)
        line = line_edits(truth, text.splitlines())
        cond_key = cond if not doc.startswith("receipt") or cond == "scan" else f"receipt_{cond}"
        cells[(cond_key, engine)].append((strict, line, len(nt), timings[(engine, f"{cond}__{doc}")], doc))

    # 실행마다 엔진 조합이 다를 수 있어(-e variants), 결과 파일에 있는 엔진만 열로 쓴다
    present = {e for (_, e) in cells}
    global ENGINES
    ENGINES = [e for e in ENGINES if e in present] + sorted(present - set(ENGINES))
    conds = [c for c in CONDITIONS] + ["receipt_photo_mild", "receipt_photo_strong"]
    labels = dict(LABELS, receipt_photo_mild="영수증 · 촬영본 약함", receipt_photo_strong="영수증 · 촬영본 강함")

    lines = ["| 조건 | " + " | ".join(ENGINES) + " |", "|---|" + "---|" * len(ENGINES)]
    for c in conds:
        row = [labels[c]]
        for e in ENGINES:
            items = cells.get((c, e))
            if not items:
                row.append("-")
                continue
            strict = sum(i[0] for i in items) / sum(i[2] for i in items) * 100
            line = sum(i[1] for i in items) / sum(i[2] for i in items) * 100
            row.append(f"{strict:.1f} / {line:.1f}")
        lines.append("| " + " | ".join(row) + " |")
    table = "\n".join(lines)

    spread = ["", "이미지별 strict CER 범위(최소~최대, %)", ""]
    for c in conds:
        parts = []
        for e in ENGINES:
            items = cells.get((c, e)) or []
            if items:
                v = [i[0] / i[2] * 100 for i in items]
                parts.append(f"{e} {min(v):.0f}~{max(v):.0f}")
        spread.append(f"- {labels[c]}: " + ", ".join(parts))

    time_lines = ["", "이미지당 처리 시간 중앙값(ms, 에뮬레이터 x86_64, 상대 비교용)", ""]
    for e in ENGINES:
        ms = [i[3] for (c, en), items in cells.items() if en == e for i in items]
        time_lines.append(f"- {e}: {statistics.median(ms):.0f} ms (최대 {max(ms)} ms)")

    report = "표의 값: strict CER / line CER (%, 낮을수록 좋음)\n\n" + table + "\n" + "\n".join(spread) + "\n" + "\n".join(time_lines) + "\n"
    print(report)
    if report_path:
        Path(report_path).write_text(report, encoding="utf-8")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
