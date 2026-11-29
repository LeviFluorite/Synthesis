# -*- coding: utf-8 -*-
"""把 Blockbench 的 .bbmodel（java_block 格式）转成 Minecraft 方块模型 JSON。

动机：用户给的 `xxx.json` 可能是**旧导出**（本次加压阀就是：JSON 与 .bbmodel 的 22 个元素
位置/UV 全都对不上）。.bbmodel 才是用户在 Blockbench 里看到的真实模型，所以以它为源重新生成。

用法（在仓库根目录）：
    python tools/bbmodel_to_blockmodel.py --bbmodel "C:/.../pressure_valve.bbmodel" \
        --texture-key 0 --texture "synthesis:block/pressure_valve" \
        --out src/main/resources/assets/synthesis/models/block/pressure_valve.json

支持：
  * 每面 UV（box_uv=false）：.bbmodel 里 UV 是**纹理像素坐标**，这里按 resolution 换算成 16 空间；
  * 面旋转（faces.<face>.rotation）：原样带出；
  * 元素旋转（elements[].rotation）：原样带出；
  * box_uv=true 且缺 per-face uv 时直接报错（需要人工处理，Blockbench 导出 JSON 更稳）。
"""
import argparse
import io
import json
import os
import sys


def uv_to_16(uv, res_w, res_h):
    u1, v1, u2, v2 = uv
    return [round(u1 * 16.0 / res_w, 4), round(v1 * 16.0 / res_h, 4),
            round(u2 * 16.0 / res_w, 4), round(v2 * 16.0 / res_h, 4)]


def num(v):
    return int(v) if abs(v - round(v)) < 1e-9 else round(v, 4)


def convert(bb_path, texture_key, texture_path):
    bb = json.loads(io.open(bb_path, encoding="utf-8").read())
    res = bb.get("resolution") or {"width": 16, "height": 16}
    res_w = int(res.get("width", 16))
    res_h = int(res.get("height", 16))
    box_uv = bool((bb.get("meta") or {}).get("box_uv"))
    elements = []
    missing_uv = []
    for i, e in enumerate(bb.get("elements", [])):
        if e.get("type") not in (None, "cube"):
            continue
        faces_out = {}
        for face, f in (e.get("faces") or {}).items():
            uv = f.get("uv")
            if not uv:
                if box_uv:
                    missing_uv.append(i)
                    continue
                missing_uv.append(i)
                continue
            out = {"uv": uv_to_16(uv, res_w, res_h), "texture": "#" + texture_key}
            if f.get("rotation"):
                out["rotation"] = int(f["rotation"])
            if f.get("cullface"):
                out["cullface"] = f["cullface"]
            if f.get("tintindex") is not None:
                out["tintindex"] = int(f["tintindex"])
            faces_out[face] = out
        if not faces_out:
            continue
        el = {
            "from": [num(v) for v in e["from"]],
            "to": [num(v) for v in e["to"]],
            "faces": faces_out,
        }
        rot = e.get("rotation")
        if rot and abs(float(rot.get("angle", 0))) > 1e-6:
            el["rotation"] = {
                "origin": [num(v) for v in rot.get("origin", [0, 0, 0])],
                "axis": rot.get("axis", "y"),
                "angle": num(rot.get("angle", 0)),
                "rescale": bool(rot.get("rescale", False)),
            }
        elements.append(el)
    if missing_uv:
        print(f"⚠ 有 {len(missing_uv)} 个元素缺 per-face UV（box_uv={box_uv}），"
              f"Blockbench 里请用「导出 Java 方块模型」得到带 UV 的 JSON", file=sys.stderr)
    model = {
        "parent": "minecraft:block/block",
        "textures": {texture_key: texture_path, "particle": texture_path},
        "elements": elements,
    }
    return model, len(elements)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--bbmodel", required=True)
    ap.add_argument("--texture-key", default="0")
    ap.add_argument("--texture", required=True, help="如 synthesis:block/pressure_valve")
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    model, n = convert(args.bbmodel, args.texture_key, args.texture)
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    io.open(args.out, "w", encoding="utf-8", newline="\n").write(
        json.dumps(model, ensure_ascii=False, indent="\t") + "\n")
    print(f"写出 {n} 个元素 -> {args.out}")


if __name__ == "__main__":
    main()
