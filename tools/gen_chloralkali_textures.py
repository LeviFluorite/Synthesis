"""生成合成模组氯碱线的占位纹理（流体/桶/盐/机器方块）。"""
import os
import random
from PIL import Image, ImageDraw

TEX = r"D:\MC备份\开发\机械动力：合成与分解\synthesis\src\main\resources\assets\synthesis\textures"
BLOCK = os.path.join(TEX, "block")
ITEM = os.path.join(TEX, "item")

random.seed(20240607)

# ---------- 探测参照尺寸 ----------
ref_still = Image.open(os.path.join(BLOCK, "crude_oil_still.png"))
ref_flow = Image.open(os.path.join(BLOCK, "crude_oil_flow.png"))
ref_bucket = Image.open(os.path.join(ITEM, "crude_oil_bucket.png"))
print("still:", ref_still.size, ref_still.mode)
print("flow:", ref_flow.size, ref_flow.mode)
print("bucket:", ref_bucket.size, ref_bucket.mode)

STILL_SIZE = ref_still.size
FLOW_SIZE = ref_flow.size


def hex2rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def fluid_texture(base_hex, size, variant=0.0, seed=0, streaks=False):
    """程序化流体纹理：低频平滑明暗 + 轻微噪声（streaks=True 时加竖向流痕）。"""
    rnd = random.Random(seed)
    base = hex2rgb(base_hex)
    w, h = size

    # 低频平滑场：4x4 随机网格双线性放大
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


def bucket_texture(target_hex, ref, seed=0):
    """以现有桶贴图为底，把彩色（流体）区域重新着色到目标色相/饱和。"""
    import colorsys
    img = ref.convert("RGBA").copy()
    w, h = img.size
    px = img.load()
    tr, tg, tb = hex2rgb(target_hex)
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


def metal_texture(base_hex, seed=0, top=False, bottom=False, accent=None):
    """16x16 金属面板：基色 + 边框高光 + 噪声。"""
    rnd = random.Random(seed)
    base = hex2rgb(base_hex)
    img = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(img)
    for y in range(16):
        for x in range(16):
            f = 1.0 + rnd.uniform(-0.07, 0.07)
            if x in (0, 15) or y in (0, 15):
                f *= 0.82  # 边框压暗
            if x in (1, 14) or y in (1, 14):
                f *= 1.10  # 内圈高光
            img.putpixel((x, y), (int(base[0] * f), int(base[1] * f), int(base[2] * f), 255))
    if accent:
        ar, ag, ab = hex2rgb(accent)
        if top:
            # 顶部：两块电极板 + 中央接线
            d.rectangle([2, 4, 5, 11], fill=(ar, ag, ab, 255))
            d.rectangle([10, 4, 13, 11], fill=(ar, ag, ab, 255))
            d.rectangle([7, 6, 8, 9], fill=(int(ar * 0.6), int(ag * 0.6), int(ab * 0.6), 255))
        if bottom:
            d.rectangle([3, 3, 12, 12], outline=(int(ar * 0.7), int(ag * 0.7), int(ab * 0.7), 255))
    return img


def front_face(base_hex, accent_hex, lit=False, seed=0):
    """机器正面：面板 + 观察窗/指示灯。"""
    img = metal_texture(base_hex, seed=seed)
    d = ImageDraw.Draw(img)
    ar, ag, ab = hex2rgb(accent_hex)
    # 上半：液位观察窗
    d.rectangle([4, 3, 11, 6], fill=(int(ar * 0.55), int(ag * 0.55), int(ab * 0.55), 255))
    d.rectangle([4, 3, 11, 6], outline=(20, 24, 30, 255))
    # 下半：指示灯（运行=亮绿，停机=暗红）
    if lit:
        d.rectangle([6, 9, 9, 11], fill=(120, 255, 140, 255))
        d.rectangle([7, 10, 8, 10], fill=(230, 255, 235, 255))
    else:
        d.rectangle([6, 9, 9, 11], fill=(90, 40, 40, 255))
        d.rectangle([7, 10, 8, 10], fill=(140, 60, 60, 255))
    return img


def salt_texture():
    """盐：白色晶粒堆。"""
    rnd = random.Random(77)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # 底部堆体
    d.ellipse([3, 4, 12, 13], fill=(238, 242, 248, 255))
    d.ellipse([4, 6, 11, 12], fill=(250, 252, 255, 255))
    # 晶体颗粒
    for _ in range(26):
        x = rnd.randint(3, 12)
        y = rnd.randint(4, 12)
        v = rnd.choice([(255, 255, 255), (232, 238, 245), (214, 222, 232)])
        d.point((x, y), fill=v + (255,))
        if rnd.random() < 0.35:
            d.point((x + 1, y), fill=v + (255,))
            d.point((x, y + 1), fill=v + (255,))
    return img


# ---------- 流体 ----------
FLUIDS = {
    "brine": ("#C6DAE6", 11),
    "chlorine": ("#D2D96B", 12),
    "naoh_solution": ("#CFE6E2", 13),
    "hydrochloric_acid": ("#DED9A0", 14),
    "bleach": ("#E9F2E2", 15),
}

for name, (color, seed) in FLUIDS.items():
    still = fluid_texture(color, STILL_SIZE, variant=-0.02, seed=seed)
    flow = fluid_texture(color, FLOW_SIZE, variant=0.03, seed=seed + 100, streaks=True)
    still.save(os.path.join(BLOCK, f"{name}_still.png"))
    flow.save(os.path.join(BLOCK, f"{name}_flow.png"))
    print("fluid:", name, STILL_SIZE, FLOW_SIZE)

# ---------- 桶 ----------
BUCKETS = {
    "brine_bucket": "#C6DAE6",
    "chlorine_bucket": "#D2D96B",
    "naoh_solution_bucket": "#CFE6E2",
    "hydrochloric_acid_bucket": "#DED9A0",
    "bleach_bucket": "#E9F2E2",
}
for name, color in BUCKETS.items():
    bucket_texture(color, ref_bucket).save(os.path.join(ITEM, f"{name}.png"))
    print("bucket:", name)

# ---------- 盐 ----------
salt_texture().save(os.path.join(ITEM, "salt.png"))
print("item: salt")

# ---------- 电解槽 ----------
metal_texture("#5C6B7A", seed=21).save(os.path.join(BLOCK, "electrolysis_cell_side.png"))
metal_texture("#4A5A69", seed=22).save(os.path.join(BLOCK, "electrolysis_cell_bottom.png"))
metal_texture("#6B7A88", seed=23, top=True, accent="#8FA8B8").save(os.path.join(BLOCK, "electrolysis_cell_top.png"))
print("block: electrolysis_cell x3")

# ---------- 电解器 ----------
metal_texture("#3F4E5C", seed=31).save(os.path.join(BLOCK, "electrolyzer_side.png"))
metal_texture("#35434F", seed=32).save(os.path.join(BLOCK, "electrolyzer_bottom.png"))
metal_texture("#4A5A6A", seed=33, top=True, accent="#7C8C9C").save(os.path.join(BLOCK, "electrolyzer_top.png"))
front_face("#3F4E5C", "#8FE3C8", lit=False, seed=34).save(os.path.join(BLOCK, "electrolyzer_front.png"))
front_face("#3F4E5C", "#8FE3C8", lit=True, seed=34).save(os.path.join(BLOCK, "electrolyzer_front_on.png"))
print("block: electrolyzer x5")

print("done")
