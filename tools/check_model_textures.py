# -*- coding: utf-8 -*-
"""校验模型贴图引用（复刻原版 BlockModel#getMaterial 规则）。

为什么需要这个工具：原版模型里「面的 texture」必须是**贴图变量名**（`#xxx`），
不是资源路径。写成 `synthesis:item/beaker` 这种路径时，原版会把整串拿去 textures 表里
查变量名，查不到就用 MissingTextureAtlasSprite —— 游戏里表现为模型形状正确但整块紫黑
（1.1.10~1.1.12 的烧杯/烧瓶就是这个 bug）。

本工具检查 synthesis 命名空间的全部模型：
  1. 每个元素面的 texture 必须以 `#` 开头；
  2. `#var` 能在本模型 + parent 链（跨 minecraft / create 命名空间）里解析出来；
  3. 解析出的贴图文件真实存在（本地 assets 或 minecraft / create jar 里）。

用法：python tools/check_model_textures.py
"""
import io
import json
import os
import re
import zipfile

REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
RES = os.path.join(REPO, "src", "main", "resources")
JARS = [
    r"D:\.minecraft\versions\1.21.1-开发与测试\1.21.1-开发与测试.jar",
    r"C:\Users\at200\.gradle\caches\modules-2\files-2.1\com.simibubi.create\create-1.21.1\6.0.10-280"
    r"\92471e8fc5ed4e3c2279001d77ebcec6fd38bcab\create-1.21.1-6.0.10-280-slim.jar",
]

# 所有可见 sprite（<ns>:<path>，不含 textures/ 与 .png）
sprites = set()
# jar 里的模型：key = "<ns>:<path>" -> (jar 路径, 内部条目名)
jar_models = {}
# 本地 synthesis 模型原文
local_models = {}

for jar in JARS:
    if not os.path.exists(jar):
        print("[WARN] 缺 jar:", jar)
        continue
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            m = re.match(r"assets/([^/]+)/textures/(.+)\.png$", n)
            if m:
                sprites.add(f"{m.group(1)}:{m.group(2)}")
            m = re.match(r"assets/([^/]+)/models/(.+)\.json$", n)
            if m:
                jar_models[f"{m.group(1)}:{m.group(2)}"] = (jar, n)

for base, _, files in os.walk(os.path.join(RES, "assets")):
    for f in files:
        p = os.path.join(base, f)
        rel = os.path.relpath(p, os.path.join(RES, "assets")).replace("\\", "/")
        m = re.match(r"([^/]+)/textures/(.+)\.png$", rel)
        if m:
            sprites.add(f"{m.group(1)}:{m.group(2)}")
            continue
        m = re.match(r"([^/]+)/models/(.+)\.json$", rel)
        if m and m.group(1) == "synthesis":
            local_models[f"synthesis:{m.group(2)}"] = io.open(p, encoding="utf-8").read()

_jar_cache = {}
_zip_cache = {}


def load_model(key):
    if key in local_models:
        return json.loads(local_models[key])
    entry = jar_models.get(key)
    if entry is None:
        return None
    if key in _jar_cache:
        return _jar_cache[key]
    jar_path, name = entry
    if jar_path not in _zip_cache:
        _zip_cache[jar_path] = zipfile.ZipFile(jar_path)
    data = json.loads(_zip_cache[jar_path].read(name).decode("utf-8", "replace"))
    _jar_cache[key] = data
    return data


def material_map(key, seen=None, depth=0):
    """沿 parent 链合并 textures 表（子覆盖父）；返回 (map, 缺失 parent 列表)。"""
    if seen is None:
        seen = set()
    if key in seen or depth > 12:
        return {}, []
    seen.add(key)
    model = load_model(key)
    if model is None:
        return {}, [key]
    parent_map, missing = {}, []
    parent = model.get("parent")
    if parent:
        if ":" in parent:
            pkey = parent
        elif parent.startswith("block/") or parent.startswith("item/") or parent.startswith("builtin/"):
            pkey = "minecraft:" + parent
        else:
            pkey = key.split(":", 1)[0] + ":" + parent
        parent_map, missing = material_map(pkey, seen, depth + 1)
    merged = dict(parent_map)
    merged.update(model.get("textures") or {})
    return merged, missing


def resolve(texmap, chain, depth=0):
    """把 #var 解析成资源路径；返回 (路径, 错误)。"""
    if depth > 12:
        return None, "贴图引用层数过深"
    if chain not in texmap:
        return None, f"变量查不到 #{chain}"
    value = texmap[chain]
    if isinstance(value, str) and value.startswith("#"):
        return resolve(texmap, value[1:], depth + 1)
    return (value if ":" in value else "minecraft:" + value), None


def main():
    problems = []
    checked = 0
    for key in sorted(local_models):
        path = key.split(":", 1)[1]
        if not (path.startswith("block/") or path.startswith("item/")):
            continue
        model = json.loads(local_models[key])
        if "elements" not in model:
            continue
        checked += 1
        texmap, missing_parent = material_map(key)
        for mp in missing_parent:
            problems.append((key, "-", f"父模型缺失 {mp}"))
        for i, element in enumerate(model.get("elements") or []):
            for face_name, face in (element.get("faces") or {}).items():
                tex = face.get("texture", "")
                where = f"el{i}.{face_name}"
                if not tex:
                    problems.append((key, where, "面没有写 texture"))
                elif not tex.startswith("#"):
                    problems.append((key, where, f"面直接写了资源路径（会紫黑）：{tex}"))
                else:
                    loc, err = resolve(texmap, tex[1:])
                    if err:
                        problems.append((key, where, err))
                    elif loc not in sprites:
                        problems.append((key, where, f"贴图文件不存在：{loc}"))

    print(f"检查 synthesis 模型 {checked} 个，发现 {len(problems)} 处问题")
    for key, where, msg in problems[:80]:
        print(f"  {key} {where} -> {msg}")
    return 0 if not problems else 1


if __name__ == "__main__":
    raise SystemExit(main())
