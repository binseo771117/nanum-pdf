# 문서 모서리 자동 검출 시험용 사진(배경 위에 원근·회전된 종이)과 정답 모서리를 만드는 생성기
"""
사용법: python generate.py <출력 폴더>
<출력 폴더>/<이름>.jpg 와 truth.json(이름 → [TL, TR, BR, BL] 픽셀 좌표)을 만든다.
시드가 고정이라 다시 돌려도 같은 결과가 나온다.
"""
import json
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONT = "C:/Windows/Fonts/malgun.ttf"
LINES = [
    "주민센터 이용 안내", "민원 창구 운영 시간이 변경됩니다.", "평일 오전 9시부터 오후 6시까지 운영합니다.",
    "여권 발급은 사진 1매와 신분증을 지참해 주십시오.", "수수료는 10년 복수여권 기준 50,000원입니다.",
    "문의 사항은 대표번호로 연락 바랍니다.", "방문 전 예약하시면 대기 시간이 줄어듭니다.",
]


def paper(w, h, rng, *, dark_block=False, tint=255):
    img = Image.new("RGB", (w, h), (tint, tint, tint - 3))
    d = ImageDraw.Draw(img)
    fnt = ImageFont.truetype(FONT, max(10, w // 34))
    y = h * 0.08
    for i in range(3):
        for line in LINES:
            d.text((w * 0.09, y), line, font=fnt, fill=(20, 20, 20))
            y += fnt.size * 1.6
        y += fnt.size
    if dark_block:
        # 문서 가장자리까지 닿는 어두운 머리띠(검출이 종이 경계를 잘못 잡기 쉬운 경우)
        d.rectangle([0, 0, w, h * 0.06], fill=(30, 40, 70))
    return img


def background(size, kind, rng):
    w, h = size
    g = np.random.default_rng(rng.randint(0, 10**6))
    if kind == "wood":
        yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
        streak = np.sin(xx / 9 + np.sin(yy / 70) * 3) * 12 + g.normal(0, 6, (h, w))
        base = np.stack([95 + streak, 62 + streak * 0.8, 40 + streak * 0.6], -1)
    elif kind == "gray":
        base = np.full((h, w, 3), 128, np.float32) + g.normal(0, 5, (h, w, 1))
    elif kind == "light":
        base = np.full((h, w, 3), 200, np.float32) + g.normal(0, 4, (h, w, 1))
    elif kind == "checker":
        yy, xx = np.mgrid[0:h, 0:w]
        on = ((xx // 60 + yy // 60) % 2).astype(np.float32)[..., None]
        base = on * np.array([235, 235, 240]) + (1 - on) * np.array([60, 90, 160])
    else:
        raise ValueError(kind)
    return Image.fromarray(np.clip(base, 0, 255).astype(np.uint8))


def coeffs(dst, src):
    """출력 좌표 dst 사각형 → 입력 좌표 src 사각형으로 가는 PIL PERSPECTIVE 계수"""
    a, b = [], []
    for (x, y), (u, v) in zip(dst, src):
        a.append([x, y, 1, 0, 0, 0, -u * x, -u * y])
        a.append([0, 0, 0, x, y, 1, -v * x, -v * y])
        b += [u, v]
    return np.linalg.solve(np.array(a, float), np.array(b, float)).tolist()


def quad(center, w, h, angle_deg, keystone, rng):
    """중심·크기·회전에 위쪽이 좁아지는 사다리꼴(keystone)과 약간의 흔들림을 더한 네 모서리 TL,TR,BR,BL"""
    cx, cy = center
    pts = [(-w / 2 * (1 - keystone), -h / 2), (w / 2 * (1 - keystone), -h / 2), (w / 2, h / 2), (-w / 2, h / 2)]
    a = math.radians(angle_deg)
    out = []
    for x, y in pts:
        x += rng.uniform(-0.02, 0.02) * w
        y += rng.uniform(-0.02, 0.02) * h
        out.append((cx + x * math.cos(a) - y * math.sin(a), cy + x * math.sin(a) + y * math.cos(a)))
    return out


def shadow(img, strength, rng):
    w, h = img.size
    angle = rng.uniform(0, 2 * math.pi)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    t = (xx / w - 0.5) * math.cos(angle) + (yy / h - 0.5) * math.sin(angle)
    t = (t - t.min()) / (t.max() - t.min())
    arr = np.asarray(img).astype(np.float32) * (1.0 - strength * t)[..., None]
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))


def noise(img, sigma, rng):
    arr = np.asarray(img).astype(np.float32)
    arr += np.random.default_rng(rng.randint(0, 10**6)).normal(0, sigma, arr.shape)
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))


# 이름, 캔버스, 배경, 종이(폭, 높이), 중심 비율, 회전, 사다리꼴, 그림자, 종이 밝기, 어두운 머리띠
CASES = [
    ("wood_tilt", (1200, 1600), "wood", (820, 1160), (0.5, 0.5), 7, 0.06, 0.15, 250, False),
    ("gray_keystone", (1200, 1600), "gray", (900, 1270), (0.5, 0.52), -2, 0.16, 0.10, 250, False),
    ("light_lowcontrast", (1200, 1600), "light", (840, 1190), (0.5, 0.5), 4, 0.05, 0.20, 240, False),
    ("checker_cloth", (1200, 1600), "checker", (760, 1075), (0.5, 0.5), -6, 0.05, 0.10, 250, False),
    ("wood_strong_shadow", (1200, 1600), "wood", (860, 1215), (0.5, 0.5), 3, 0.08, 0.50, 250, False),
    ("gray_small_rotated", (1200, 1600), "gray", (480, 680), (0.45, 0.55), 20, 0.04, 0.10, 250, False),
    ("wood_landscape_receipt", (1600, 1200), "wood", (380, 1000), (0.5, 0.5), -10, 0.03, 0.15, 248, False),
    ("gray_dark_header", (1200, 1600), "gray", (880, 1245), (0.5, 0.5), -4, 0.07, 0.15, 250, True),
]


def main(out_dir):
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    truth = {}
    for i, (name, canvas, bg, (pw, ph), (fx, fy), angle, keystone, shade, tint, header) in enumerate(CASES):
        rng = random.Random(1000 + i)
        doc = paper(pw, ph, rng, dark_block=header, tint=tint)
        corners = quad((canvas[0] * fx, canvas[1] * fy), pw, ph, angle, keystone, rng)
        src = [(0, 0), (pw, 0), (pw, ph), (0, ph)]
        c = coeffs(corners, src)
        warped = doc.transform(canvas, Image.PERSPECTIVE, c, Image.BICUBIC)
        mask = Image.new("L", (pw, ph), 255).transform(canvas, Image.PERSPECTIVE, c, Image.BICUBIC)
        img = background(canvas, bg, rng)
        img.paste(warped, (0, 0), mask)
        img = shadow(img, shade, rng).filter(ImageFilter.GaussianBlur(1.0))
        img = noise(img, 5, rng)
        img.save(out / f"{name}.jpg", quality=82)
        truth[f"{name}.jpg"] = [[round(x, 1), round(y, 1)] for x, y in corners]
    (out / "truth.json").write_text(json.dumps(truth, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main(sys.argv[1])
