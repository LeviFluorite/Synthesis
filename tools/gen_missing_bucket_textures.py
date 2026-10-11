# 补齐缺失的流体桶贴图：从对应的流体方块贴图取平均色，用现有桶做底重着色。
# 用法: python gen_missing_bucket_textures.py
import os, colorsys
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "synthesis")
ITEM = os.path.join(ASSETS, "textures", "item")
BLOCK = os.path.join(ASSETS, "textures", "block")
REF = os.path.join(ITEM, "crude_oil_bucket.png")


def hex2rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def bucket_texture(target_rgb, ref):
    """以现有桶贴图为底，把彩色（流体）区域重新着色到目标色相/饱和。"""
    img = ref.convert("RGBA").copy()
    w, h = img.size
    px = img.load()
    tr, tg, tb = target_rgb
    th, ts, tv = colorsys.rgb_to_hsv(tr / 255, tg / 255, tb / 255)
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            hh, ss, vv = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if ss > 0.18 and vv > 0.12:  # 彩色像素 = 流体部分
                nr, ng, nb = colorsys.hsv_to_rgb(th, max(0.35, min(1.0, ts * 0.9 + ss * 0.1)), vv)
                px[x, y] = (int(nr * 255), int(ng * 255), int(nb * 255), a)
    return img


def fluid_avg_color(fluid_png):
    """取流体贴图不透明像素的平均色。"""
    img = Image.open(fluid_png).convert("RGBA")
    w, h = img.size
    px = img.load()
    rs = gs = bs = n = 0
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a < 32:
                continue
            rs += r; gs += g; bs += b; n += 1
    if n == 0:
        return (200, 200, 200)
    return (rs // n, gs // n, bs // n)


JOBS = [
    # (物品名, 流体贴图名) —— 流体贴图取平均色，保证桶色与方块内流体一致
    # 2026-10 修复：6 个气体桶贴图上下颠倒（旧生成器模板反了），用正确模板重生成
    ("nitric_acid", "nitric_acid_still"),
    ("viscose", "viscose_still"),
    ("water_gas", "water_gas_still"),
    ("oxygen", "oxygen_still"),
    ("nitrogen", "nitrogen_still"),
    ("hydrogen", "hydrogen_still"),
    ("carbon_dioxide", "carbon_dioxide_still"),
    ("ammonia", "ammonia_still"),
]

ref = Image.open(REF)
for name, fluid in JOBS:
    fluid_png = os.path.join(BLOCK, f"{fluid}.png")
    if not os.path.exists(fluid_png):
        print(f"[跳过] 流体贴图不存在: {fluid_png}")
        continue
    color = fluid_avg_color(fluid_png)
    out = os.path.join(ITEM, f"{name}_bucket.png")
    bucket_texture(color, ref).save(out)
    print(f"[完成] {name}_bucket.png  流体平均色 RGB{color}")
