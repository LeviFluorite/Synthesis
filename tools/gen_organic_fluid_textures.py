# 有机合成常温液体（检测系统采样用）—— 流体贴图 + 桶贴图生成
# 6 种液体：甲醇/乙醇/丙酮/苯/甲苯/乙酸乙酯
# 流体贴图：沿用 gen_chloralkali_textures.py 的程序化「低频明暗 + 噪声 / 竖向流痕」画法，16x16
# 桶贴图：沿用 gen_missing_bucket_textures.py 的「彩色（液体）像素重着色」画法，以 crude_oil_bucket.png 为模板
# 用法: python tools/gen_organic_fluid_textures.py
import os
import random
import colorsys
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "synthesis")
BLOCK = os.path.join(ASSETS, "textures", "block")
ITEM = os.path.join(ASSETS, "textures", "item")


def hex2rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def fluid_texture(base_hex, size, variant=0.0, seed=0, streaks=False):
    """程序化流体纹理：低频平滑明暗 + 轻微噪声（streaks=True 时加竖向流痕）。"""
    rnd = random.Random(seed)
    base = hex2rgb(base_hex)
    w, h = size

    g = 4
    grid = [[rnd.uniform(-1.0, 1.0) for _ in range(g + 1)] for _ in range(g + 1)]
    field = [[0.0] * w for _ in range(h)]
    for y in range(h):
        fy = y / (h - 1) * g
        y0 = min(int(fy), g - 1)
        ty = fy - y0
        for x in range(w):
            fx = x / (w - 1) * g
            x0 = min(int(fx), g - 1)
            tx = fx - x0
            v00 = grid[y0][x0]
            v10 = grid[y0][x0 + 1]
            v01 = grid[y0 + 1][x0]
            v11 = grid[y0 + 1][x0 + 1]
            v = (v00 * (1 - tx) + v10 * tx) * (1 - ty) + (v01 * (1 - tx) + v11 * tx) * ty
            field[y][x] = v

    img = Image.new("RGBA", size)
    px = img.load()
    for y in range(h):
        for x in range(w):
            f = 1.0 + 0.045 * field[y][x] + variant
            if streaks:
                f += 0.03 * (1 if (x + y // 3) % 5 < 2 else -1)
            f += rnd.uniform(-0.02, 0.02)
            px[x, y] = (
                max(0, min(255, int(base[0] * f))),
                max(0, min(255, int(base[1] * f))),
                max(0, min(255, int(base[2] * f))),
                255,
            )
    return img


def is_liquid(r, g, b):
    """彩色（非灰桶体）像素 = 流体部分。"""
    h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    return s > 0.18 and v > 0.12


def bucket_texture(target_rgb, ref):
    """以模板桶为底，把彩色（流体）区域重新着色到目标色相/饱和（保留模板明度层次）。"""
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
            if is_liquid(r, g, b):
                nr, ng, nb = colorsys.hsv_to_rgb(th, max(0.35, min(1.0, ts * 0.9 + ss * 0.1)), vv)
                px[x, y] = (int(nr * 255), int(ng * 255), int(nb * 255), a)
    return img


# (流体 id, 流体贴图基色, 桶液体目标色, 种子[, 是否倒置])
# 色相约定：甲醇近无色（极淡蓝白）/ 乙醇浅琥珀 / 丙酮透明（极淡青白）/
#          苯无色偏蓝 / 甲苯无色偏蓝紫 / 乙酸乙酯淡黄 /
#          乙醛无色 / 乙酸淡黄 / 苯酚淡粉 / 氯甲烷无色（气体，桶正立：M=50.5 > 空气 29）/
#          液化氯甲烷淡青 / 氯仿无色偏蓝 / 乙二醇淡绿 / 甘油淡黄（极粘稠）
JOBS = [
    ("methanol",     "#E8EEF2", "#DCE6EC", 41),
    ("ethanol",      "#E8C87A", "#E8C87A", 42),
    ("acetone",      "#EAF2F2", "#E2EEEE", 43),
    ("benzene",      "#DDE6F0", "#D6E0F0", 44),
    ("toluene",      "#E2E4EE", "#DEE2F0", 45),
    ("ethyl_acetate", "#F0E8C0", "#F0E4B0", 46),
    # ---- 第二轮：其余 7 种流体 + 液化氯甲烷 ----
    ("acetaldehyde", "#ECF1F3", "#DCE8EA", 51),
    ("acetic_acid",  "#F2EAC8", "#F0DFA8", 52),
    ("phenol",       "#F0DCE0", "#EED2D8", 53),
    ("chloromethane", "#D8E8EC", "#CFE2E6", 54, False),
    ("liquefied_chloromethane", "#D0E8E0", "#C8E2DA", 55),
    ("chloroform",   "#DEE8F2", "#D6E2F0", 56),
    ("ethylene_glycol", "#DCF0DC", "#CFEBCF", 57),
    ("glycerol",     "#EEDFA8", "#E8DDA0", 58),
    # ---- 第三轮：异丙苯（苯酚/丙酮的异丙苯法中间体，无色略带暖调） ----
    ("cumene",       "#EDE6D6", "#E6DCC6", 59),
]


def benzoic_acid_texture():
    """苯甲酸：白色晶体粉末堆（16x16），与盐/石盐的粉末工艺一致。"""
    rnd = random.Random(20240608)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse([3, 5, 12, 13], fill=(238, 240, 244, 255))
    d.ellipse([4, 7, 11, 12], fill=(250, 251, 253, 255))
    for _ in range(24):
        x = rnd.randint(3, 12)
        y = rnd.randint(5, 12)
        v = rnd.choice([(255, 255, 255), (234, 238, 244), (218, 224, 232)])
        d.point((x, y), fill=v + (255,))
        if rnd.random() < 0.3:
            d.point((x + 1, y), fill=v + (255,))
            d.point((x, y + 1), fill=v + (255,))
    return img


def main():
    import sys
    only = set(sys.argv[1:])          # 可选：只重生成指定流体（例如 `python tools/gen_organic_fluid_textures.py cumene`）
    ref_still = Image.open(os.path.join(BLOCK, "crude_oil_still.png"))
    ref_flow = Image.open(os.path.join(BLOCK, "crude_oil_flow.png"))
    ref_bucket = Image.open(os.path.join(ITEM, "crude_oil_bucket.png"))
    still_size = ref_still.size
    flow_size = ref_flow.size

    for job in JOBS:
        name, still_hex, bucket_hex, seed = job[0], job[1], job[2], job[3]
        if only and name not in only:
            continue
        flip = job[4] if len(job) > 4 else False
        still = fluid_texture(still_hex, still_size, variant=-0.02, seed=seed)
        flow = fluid_texture(still_hex, flow_size, variant=0.03, seed=seed + 100, streaks=True)
        still.save(os.path.join(BLOCK, f"{name}_still.png"))
        flow.save(os.path.join(BLOCK, f"{name}_flow.png"))
        bucket = bucket_texture(hex2rgb(bucket_hex), ref_bucket)
        if flip:
            bucket = bucket.transpose(Image.FLIP_TOP_BOTTOM)
        bucket.save(os.path.join(ITEM, f"{name}_bucket.png"))
        print(f"[完成] {name}: still/flow {still_size}，bucket 目标色 {bucket_hex}")

    if not only:
        benzoic_acid_texture().save(os.path.join(ITEM, "benzoic_acid.png"))
        print("[完成] benzoic_acid: 固体粉末物品贴图")


if __name__ == "__main__":
    main()
