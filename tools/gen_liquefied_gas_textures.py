# 补充液化气体贴图生成工具（液氢 / 液氯 / 液态水煤气 / 液态粗煤气 / 液态混合三碳烃 / 液态混合四碳烃）
#
# 复用现有「液化氧气」的液体贴图作为底（同样是低温液化气，含水波明暗纹理），
# 只重上色相/饱和度、保留逐像素明度层次 —— 不引入新美术风格（任务要求）。
#
# 产出的 16x16 still/flow 文本贴图会再乘上 SynthesisFluids 里的 tintColor，
# 这里按「目标 tint 反推贴图基准色」，脚本末尾会打印最终渲染近似色，方便核对。
#
# 桶贴图沿用 tools/gen_missing_bucket_textures.py 的做法：
# 以现有液化气桶为模板，把彩色（流体）区域重新着色。液化气体是液体，不执行倒置。
#
# 用法: python gen_liquefied_gas_textures.py
import colorsys
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "synthesis")
BLOCK = os.path.join(ASSETS, "textures", "block")
ITEM = os.path.join(ASSETS, "textures", "item")

# 统一的底图（现有液化气体贴图）
SRC_STILL = os.path.join(BLOCK, "liquefied_oxygen_still.png")
SRC_FLOW = os.path.join(BLOCK, "liquefied_oxygen_flow.png")
# 桶模板（现有液化气桶，彩色区域=流体）
REF_BUCKET = os.path.join(ITEM, "liquefied_oxygen_bucket.png")

# (流体 id, 贴图基准色, 游戏内 tint(ARGB), 说明)
JOBS = [
    ("liquefied_hydrogen",          (215, 235, 245), 0xF0E0F0FF, "液氢 浅蓝白"),
    ("liquefied_chlorine",          (210, 225, 150), 0xF0F0FFC8, "液氯 黄绿"),
    ("liquefied_water_gas",         (165, 180, 195), 0xF0D0E0F0, "液态水煤气 灰蓝"),
    ("liquefied_crude_coal_gas",    (130, 130, 135), 0xF0B8B8C0, "液态粗煤气 深灰"),
    ("liquefied_mixed_c3",          (215, 165, 110), 0xF0F0D0A0, "液态混合三碳烃 橙"),
    ("liquefied_mixed_c4",          (200, 140, 80),  0xF0E8B880, "液态混合四碳烃 深橙"),
]


def hsv(r, g, b):
    return colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)


def rgb(h, s, v):
    r, g, b = colorsys.hsv_to_rgb(h, s, v)
    return (int(r * 255), int(g * 255), int(b * 255))


def avg_value(img):
    px = img.load()
    vs = [hsv(*px[x, y][:3])[2] for y in range(img.height) for x in range(img.width) if px[x, y][3] > 0]
    return sum(vs) / len(vs)


def avg_rgb(img):
    px = img.load()
    rs = gs = bs = n = 0
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = px[x, y]
            if a < 32:
                continue
            rs += r
            gs += g
            bs += b
            n += 1
    return (rs // n, gs // n, bs // n)


def recolor(src, target, avg_v):
    """保留底图逐像素明度层次，把色相/饱和度换成目标色（贴图基准色）。"""
    th, ts, tv = hsv(*target)
    out = src.convert("RGBA").copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            _, _, _, a = px[x, y]
            if a == 0:
                continue
            v = hsv(*px[x, y][:3])[2]
            nv = max(0.0, min(1.0, v / avg_v * tv))
            px[x, y] = rgb(th, ts, nv) + (a,)
    return out


def bucket_target(color, min_v=0.55, max_s=0.45):
    """液体桶内液体的目标色：保留流体本身的色相/饱和度（深灰就保持低饱和），只抬高明度下限。"""
    h, s, v = hsv(*color)
    s = min(s, max_s)
    v = max(v, min_v)
    return rgb(h, s, v)


def is_liquid(r, g, b):
    _, s, v = hsv(r, g, b)
    return s > 0.18 and v > 0.12


def bucket_texture(target_rgb, ref):
    """以模板桶为底，把彩色（流体）区域重新着色到目标色相/饱和（保留明度层次）。

    色相/饱和度用目标色本身（低饱和的「深灰」流体不会被强制拉成蓝色）。
    """
    img = ref.convert("RGBA").copy()
    px = img.load()
    th, ts, _ = hsv(*target_rgb)
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            _, ss, vv = hsv(r, g, b)
            if is_liquid(r, g, b):
                s = max(0.04, min(1.0, ts * 0.9 + ss * 0.1))
                px[x, y] = rgb(th, s, vv) + (a,)
    return img


def tint_argb_to_rgb(tint):
    return ((tint >> 16) & 0xFF, (tint >> 8) & 0xFF, tint & 0xFF)


def main():
    src_still = Image.open(SRC_STILL).convert("RGBA")
    src_flow = Image.open(SRC_FLOW).convert("RGBA")
    ref_bucket = Image.open(REF_BUCKET).convert("RGBA")
    v_still = avg_value(src_still)
    v_flow = avg_value(src_flow)

    for name, target, tint, label in JOBS:
        still = recolor(src_still, target, v_still)
        flow = recolor(src_flow, target, v_flow)
        still.save(os.path.join(BLOCK, name + "_still.png"))
        flow.save(os.path.join(BLOCK, name + "_flow.png"))

        # 游戏内近似色 = 贴图平均色 × tint（BaseFluidType 的 getTintColor）
        tr, tg, tb = tint_argb_to_rgb(tint)
        sr, sg, sb = avg_rgb(still)
        eff = (sr * tr // 255, sg * tg // 255, sb * tb // 255)

        bucket_color = bucket_target(eff)
        bucket_texture(bucket_color, ref_bucket).save(os.path.join(ITEM, name + "_bucket.png"))

        print(f"[完成] {name}: 贴图基准色{target} tint=0x{tint:08X} → 渲染近似色{eff} 桶内色{bucket_color}  ({label})")


if __name__ == "__main__":
    main()
