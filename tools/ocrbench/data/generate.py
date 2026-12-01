# OCR 비교용 한국어 문서 이미지를 정답 텍스트에서 조건별(스캔·촬영 모사·저해상도)로 렌더하는 생성기
"""
사용법: python generate.py <출력 폴더>
truth/*.txt 를 읽어 <출력 폴더>/<조건>__<문서>.jpg|png 를 만든다.
같은 시드를 쓰므로 다시 돌려도 같은 이미지가 나온다.
"""
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).parent
FONTS = Path("C:/Windows/Fonts")
GOTHIC = FONTS / "malgun.ttf"
SERIF = FONTS / "batang.ttc"

DOC_PX_PER_PT = 300 / 72  # 300dpi 기준
DOC_FONT_PT = 11
RECEIPT_FONT_PT = 8


def font(path, pt):
    return ImageFont.truetype(str(path), round(pt * DOC_PX_PER_PT))


def check_glyphs(fnt, text, name):
    """폰트에 없는 글자는 .notdef(두부)로 그려져 OCR 오류로 잘못 집계된다. 미리 막는다."""
    def glyph(ch):
        im = Image.new("L", (fnt.size * 2, fnt.size * 2))
        ImageDraw.Draw(im).text((0, 0), ch, font=fnt, fill=255)
        return im.tobytes()

    notdef = glyph("\U0010fffd")
    for ch in set(text) - {" ", "\n"}:
        if glyph(ch) == notdef:
            raise SystemExit(f"{name}: 폰트에 '{ch}'(U+{ord(ch):04X}) 글리프가 없음")


def render_document(lines, fnt, width=2480, margin=300, ink=(0, 0, 0)):
    line_h = round(fnt.size * 1.7)
    height = margin * 2 + line_h * len(lines)
    img = Image.new("RGB", (width, height), "white")
    d = ImageDraw.Draw(img)
    for i, line in enumerate(lines):
        d.text((margin, margin + i * line_h), line, font=fnt, fill=ink)
    return img


def render_receipt(lines, fnt, width=945, margin=60):
    """품목 줄은 이름(왼쪽)·수량(가운데)·금액(오른쪽 정렬) 칸으로 배치한다."""
    line_h = round(fnt.size * 1.6)
    img = Image.new("RGB", (width, margin * 2 + line_h * len(lines)), "white")
    d = ImageDraw.Draw(img)
    for i, line in enumerate(lines):
        y = margin + i * line_h
        parts = line.split(" ")
        if len(parts) >= 3 and parts[-1].replace(",", "").lstrip("-").isdigit() and parts[-2].isdigit():
            name, qty, price = " ".join(parts[:-2]), parts[-2], parts[-1]
            d.text((margin, y), name, font=fnt, fill="black")
            d.text((width * 0.62, y), qty, font=fnt, fill="black")
            d.text((width - margin - d.textlength(price, font=fnt), y), price, font=fnt, fill="black")
        elif len(parts) >= 2 and parts[-1].replace(",", "").lstrip("-").isdigit():
            label, price = " ".join(parts[:-1]), parts[-1]
            d.text((margin, y), label, font=fnt, fill="black")
            d.text((width - margin - d.textlength(price, font=fnt), y), price, font=fnt, fill="black")
        else:
            d.text((margin, y), line, font=fnt, fill="black")
    return img


def shadow(img, strength, rng):
    """한쪽에서 들어오는 조명 그라데이션(그림자)을 곱한다."""
    w, h = img.size
    angle = rng.uniform(0, 2 * math.pi)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    t = (xx / w - 0.5) * math.cos(angle) + (yy / h - 0.5) * math.sin(angle)
    t = (t - t.min()) / (t.max() - t.min())
    gain = 1.0 - strength * t
    arr = np.asarray(img).astype(np.float32) * gain[..., None]
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))


def noise(img, sigma, rng):
    arr = np.asarray(img).astype(np.float32)
    arr += np.random.default_rng(rng.randint(0, 10**6)).normal(0, sigma, arr.shape)
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))


def scale(img, factor):
    w, h = img.size
    return img.resize((max(1, round(w * factor)), max(1, round(h * factor))), Image.LANCZOS)


def photo(img, rng, *, tilt, shade, blur, factor, sigma):
    """잘라내고 바로 세운 휴대폰 촬영본 모사: 약간의 기울기, 그림자, 흐림, 해상도 저하, 센서 노이즈."""
    out = img.rotate(rng.uniform(-tilt, tilt), resample=Image.BICUBIC, expand=False, fillcolor="white")
    out = shadow(out, shade, rng)
    out = out.filter(ImageFilter.GaussianBlur(blur))
    out = scale(out, factor)
    return noise(out, sigma, rng)


def perspective(img, rng):
    """정면이 아닌 각도에서 찍어 사다리꼴로 보이는 원본 사진(가장 나쁜 경우). 책상 배경을 깐다."""
    w, h = img.size
    pad = round(w * 0.08)
    canvas = Image.new("RGB", (w + pad * 2, h + pad * 2), (120, 105, 90))
    canvas.paste(img, (pad, pad))
    cw, ch = canvas.size
    k = 0.07 * cw
    # 위쪽이 좁아지는 사다리꼴: 출력 사각형의 각 꼭짓점이 원본의 어느 점에서 오는지
    src = [(pad - k, pad), (cw - pad + k, pad), (cw - pad, ch - pad), (pad, ch - pad)]
    dst = [(0, 0), (cw, 0), (cw, ch), (0, ch)]
    coeffs = _perspective_coeffs(dst, src)
    out = canvas.transform(canvas.size, Image.PERSPECTIVE, coeffs, Image.BICUBIC, fillcolor=(120, 105, 90))
    return out


def _perspective_coeffs(dst, src):
    a = []
    for (x, y), (u, v) in zip(dst, src):
        a.append([x, y, 1, 0, 0, 0, -u * x, -u * y])
        a.append([0, 0, 0, x, y, 1, -v * x, -v * y])
    b = [c for p in src for c in p]
    return np.linalg.solve(np.array(a, dtype=float), np.array(b, dtype=float)).tolist()


def save(img, path, jpeg_quality=None):
    if jpeg_quality:
        img.save(path.with_suffix(".jpg"), quality=jpeg_quality)
    else:
        img.save(path.with_suffix(".png"))


def main(out_dir):
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    gothic = font(GOTHIC, DOC_FONT_PT)
    serif = font(SERIF, DOC_FONT_PT)
    receipt_font = font(GOTHIC, RECEIPT_FONT_PT)

    for truth in sorted((HERE / "truth").glob("*.txt")):
        lines = truth.read_text(encoding="utf-8").strip().split("\n")
        text = "\n".join(lines)
        rng = random.Random(truth.stem)
        name = truth.stem
        if name == "layout_dense":
            # 속도·페이지 분할 점검용: 글이 꽉 찬 A4 한 장(45줄)
            check_glyphs(gothic, text, name)
            page = Image.new("RGB", (2480, 3508), "white")
            d = ImageDraw.Draw(page)
            for i, line in enumerate(lines):
                d.text((200, 200 + i * 68), line, font=gothic, fill="black")
            save(page, out / f"scan_gothic__{name}")
            continue
        if name == "layout_twocol":
            # 2단 편집 문서: 왼쪽 단(문서 1·2) 다음 오른쪽 단(문서 3·4)이 읽는 순서다
            small = font(GOTHIC, 8)
            check_glyphs(small, text, name)
            docs = sorted((HERE / "truth").glob("doc*.txt"))
            cols = [
                [l for p in docs[:2] for l in p.read_text(encoding="utf-8").strip().split("\n")],
                [l for p in docs[2:4] for l in p.read_text(encoding="utf-8").strip().split("\n")],
            ]
            page = Image.new("RGB", (2480, 3508), "white")
            d = ImageDraw.Draw(page)
            for c, col in enumerate(cols):
                for i, line in enumerate(col):
                    d.text((150 + c * 1170, 200 + i * 56), line, font=small, fill="black")
            save(page, out / f"scan_gothic__{name}")
            continue
        if name.startswith("receipt"):
            check_glyphs(receipt_font, text, name)
            base = render_receipt(lines, receipt_font)
            save(base, out / f"scan__{name}")
            save(photo(base, rng, tilt=0.6, shade=0.15, blur=0.8, factor=2 / 3, sigma=5), out / f"photo_mild__{name}", 85)
            save(photo(base, rng, tilt=1.5, shade=0.35, blur=1.5, factor=1 / 2, sigma=12), out / f"photo_strong__{name}", 70)
            continue

        check_glyphs(gothic, text, name)
        check_glyphs(serif, text, name)
        base = render_document(lines, gothic)
        save(base, out / f"scan_gothic__{name}")
        save(render_document(lines, serif), out / f"scan_serif__{name}")
        save(photo(base, rng, tilt=0.6, shade=0.15, blur=0.8, factor=2 / 3, sigma=5), out / f"photo_mild__{name}", 85)
        save(photo(base, rng, tilt=1.5, shade=0.35, blur=1.5, factor=1 / 2, sigma=12), out / f"photo_strong__{name}", 70)
        persp = perspective(shadow(base, 0.25, rng), rng).filter(ImageFilter.GaussianBlur(1.0))
        save(noise(scale(persp, 0.6), 8, rng), out / f"photo_perspective__{name}", 80)
        save(scale(base, 1 / 3), out / f"lowres_100dpi__{name}", 85)

    print("생성 완료:", len(list(out.iterdir())), "개")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else HERE / "images")
