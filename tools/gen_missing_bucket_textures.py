# 流体桶贴图生成 / 修复工具
# - 从对应流体贴图取平均色（可叠加游戏内 tint），用原油桶模板重着色
# - 模板液体过暗会拖累所有生成桶，自动先提亮模板液体
# - 目标色强制淡色化（贴图规范：气体桶都是「淡蓝/淡青白/淡黄绿」）
# - 气体桶倒置规则（用户指定）：气体密度 < 空气密度(约29 g/mol) → 桶倒置
# 用法: python gen_missing_bucket_textures.py
import os, colorsys
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "synthesis")
ITEM = os.path.join(ASSETS, "textures", "item")
BLOCK = os.path.join(ASSETS, "textures", "block")
REF = os.path.join(ITEM, "crude_oil_bucket.png")

# 模板液体提亮系数：原油桶液体太暗（用户反馈），生成前先提亮模板本身
TEMPLATE_BRIGHTEN = 1.5


def hex2rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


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


def pale(color, max_s=0.42, min_v=0.86):
    """目标色淡色化：限制饱和度、抬高明度下限。"""
    h, s, v = colorsys.rgb_to_hsv(color[0] / 255, color[1] / 255, color[2] / 255)
    s = min(s, max_s)
    v = max(v, min_v)
    r, g, b = colorsys.hsv_to_rgb(h, s, v)
    return (int(r * 255), int(g * 255), int(b * 255))


def brighten_liquid(path, factor, save=True):
    """提亮贴图的液体部分（彩色像素），返回新图。"""
    img = Image.open(path).convert("RGBA")
    w, h = img.size
    px = img.load()
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            if is_liquid(r, g, b):
                h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
                nr, ng, nb = colorsys.hsv_to_rgb(h, s, min(1.0, v * factor))
                px[x, y] = (int(nr * 255), int(ng * 255), int(nb * 255), a)
    if save:
        img.save(path)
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


# (物品名, 流体贴图名, 是否倒置[, 游戏内 tint ARGB])
JOBS = [
    ("nitric_acid", "nitric_acid_still", False),
    ("viscose", "viscose_still", False),
    ("water_gas", "water_gas_still", True),      # 密度 ~20 < 29 → 倒置
    ("oxygen", "oxygen_still", False),           # 32 > 29 → 正立
    ("nitrogen", "nitrogen_still", True),        # 28.0 < 29 → 倒置
    ("hydrogen", "hydrogen_still", True),        # 2 → 倒置
    ("carbon_dioxide", "carbon_dioxide_still", False),  # 44 → 正立
    ("ammonia", "ammonia_still", True),          # 17 → 倒置
    # 液化空气没有独立贴图，借用 lpg_still 并叠加流体类型的淡蓝染色 0xB8D8FF
    ("liquefied_air", "lpg_still", False, 0xB8D8FF),
]

# 氯碱 5 桶：gen_chloralkali_textures.py 里的规范色（当年从旧暗模板生成，随新模板一起重生成）
CHLORALKALI_JOBS = [
    ("brine", "#C6DAE6"),
    ("chlorine", "#D2D96B"),
    ("naoh_solution", "#CFE6E2"),
    ("hydrochloric_acid", "#DED9A0"),
    ("bleach", "#E9F2E2"),
]


def main():
    # 1) 模板液体提亮 —— 用原始快照作为基准，保证脚本可重复运行不累积过曝
    base_path = os.path.join(os.path.dirname(__file__), "template_crude_oil_bucket.png")
    if os.path.exists(base_path):
        base = Image.open(base_path).convert("RGBA")
    else:
        # 首次运行：当前文件若已被提亮过，先近似还原，再存为基准快照
        base = brighten_liquid(REF, 1 / TEMPLATE_BRIGHTEN, save=False)
        base.save(base_path)
        print("[模板] 已创建原始快照 tools/template_crude_oil_bucket.png")
    brighten_liquid(base_path, TEMPLATE_BRIGHTEN, save=True)
    print(f"[模板] crude_oil_bucket.png 液体部分已按快照提亮 ×{TEMPLATE_BRIGHTEN}")
    ref = Image.open(REF)

    # 2) 流体取色系列
    for job in JOBS:
        name, fluid, flip = job[0], job[1], job[2]
        tint = job[3] if len(job) > 3 else None
        fluid_png = os.path.join(BLOCK, f"{fluid}.png")
        if not os.path.exists(fluid_png):
            print(f"[跳过] 流体贴图不存在: {fluid_png}")
            continue
        color = pale(fluid_avg_color(fluid_png))
        if tint is not None:
            tr, tg, tb = ((tint >> 16) & 0xFF, (tint >> 8) & 0xFF, tint & 0xFF)
            color = pale((color[0] * tr // 255, color[1] * tg // 255, color[2] * tb // 255))
        out = os.path.join(ITEM, f"{name}_bucket.png")
        img = bucket_texture(color, ref)
        if flip:
            img = img.transpose(Image.FLIP_TOP_BOTTOM)
        img.save(out)
        print(f"[完成] {name}_bucket.png  目标色 RGB{color}  {'倒置' if flip else '正立'}")

    # 3) 氯碱系列（规范色）
    for name, hexcolor in CHLORALKALI_JOBS:
        color = pale(hex2rgb(hexcolor))
        out = os.path.join(ITEM, f"{name}_bucket.png")
        bucket_texture(color, ref).save(out)
        print(f"[完成] {name}_bucket.png  规范色 {hexcolor} → RGB{color}  正立")


if __name__ == "__main__":
    main()
