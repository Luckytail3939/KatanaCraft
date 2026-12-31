"""神格「鎖蛇・海神穿ち」の技名（深い藍の文字に、水の青い縁取り。黄泉還りの題字と同じ流れで使う）。python3 watatsumi_title.py 出力先"""
import numpy as np, json, sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
OUT = sys.argv[1]
def make(text, font_path, size, H, pad, out, idx=0, track=0):
    font = ImageFont.truetype(font_path, size, index=idx)
    # 文字ごとの幅
    widths = [font.getbbox(ch)[2] - font.getbbox(ch)[0] if ch.strip() else size * 0.35 for ch in text]
    adv = [font.getlength(ch) + track for ch in text]
    W = int(sum(adv) + pad * 2)
    mask = Image.new('L', (W, H), 0); d = ImageDraw.Draw(mask)
    x = pad; bounds = []
    for ch, a in zip(text, adv):
        d.text((x, H / 2), ch, font=font, fill=255, anchor='lm')
        bounds.append((x, x + a)); x += a
    m = np.asarray(mask, np.float32) / 255
    rng = np.random.default_rng(3)
    # 墨のかすれ: 横に流れる筋で、ところどころ薄くする
    yy, xx = np.mgrid[0:H, 0:W]
    streak = np.zeros((H, W), np.float32)
    for k in range(40):
        y0 = rng.uniform(0, H); w = rng.uniform(1.5, 5); x0 = rng.uniform(0, W); L = rng.uniform(W * 0.05, W * 0.3)
        band = np.exp(-((yy - y0) / w) ** 2) * ((xx > x0) & (xx < x0 + L))
        streak = np.maximum(streak, band * rng.uniform(0.3, 0.8))
    ink = m * (1 - 0.55 * streak)
    # 文字の縁から外へ青いふち（にじむ光）
    dil = mask.filter(ImageFilter.MaxFilter(9))
    edge = np.asarray(dil.filter(ImageFilter.GaussianBlur(3)), np.float32) / 255
    glow = np.asarray(mask.filter(ImageFilter.MaxFilter(15)).filter(ImageFilter.GaussianBlur(10)), np.float32) / 255
    rgb = np.zeros((H, W, 3), np.float32); a = np.zeros((H, W), np.float32)
    # 外の光（青）
    a = np.maximum(a, glow * 0.55); rgb = np.where(glow[..., None] > 0, np.array([20, 90, 200]), rgb)
    # 縁（明るい水色）
    e = np.clip(edge - m * 0.95, 0, 1)
    rgb = rgb * (1 - e[..., None]) + np.array([125, 215, 255]) * e[..., None]; a = np.maximum(a, e)
    # 墨（黒、かすれた所は水の青がのぞく）
    inkc = np.array([4, 12, 34]) * (1 - streak[..., None]) + np.array([24, 84, 150]) * streak[..., None]
    rgb = rgb * (1 - ink[..., None]) + inkc * ink[..., None]; a = np.maximum(a, ink)
    # 飛び散った墨の点
    for k in range(14):
        cx, cy, r = rng.uniform(0, W), rng.uniform(0, H), rng.uniform(2, 6)
        dd = ((xx - cx) ** 2 + (yy - cy) ** 2) < r * r
        rgb[dd] = [90, 190, 250]; a[dd] = np.maximum(a[dd], 0.85)
    img = np.dstack([rgb, a[..., None] * 255]).clip(0, 255).astype(np.uint8)
    Image.fromarray(img, 'RGBA').save(f'{OUT}/{out}')
    split = [round(((bounds[i][1] + bounds[i + 1][0]) / 2) / W, 3) for i in range(len(bounds) - 1)]
    return W, H, split
ja = make('鎖蛇・海神穿ち', '/usr/share/fonts/opentype/noto/NotoSerifCJK-Black.ttc', 240, 368, 40, 'watatsumi_title_ja.png', idx=0)
en = make('WATATSUMI UGACHI', '/usr/share/fonts/opentype/noto/NotoSerifCJK-Black.ttc', 160, 230, 40, 'watatsumi_title_en.png', idx=0, track=8)
print(json.dumps({'ja': ja, 'en': en}))
