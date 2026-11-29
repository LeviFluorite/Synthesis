# -*- coding: utf-8 -*-
"""校验本模组 data/ 配方里引用的物品 id 是否真实存在。

动机：1.1.x 里传送带的序列组装配方把结果写成了 `create:belt`（那是**方块** id），
真实物品 id 是 `create:belt_connector` → 整条配方解析失败、JEI 不显示、产线冲压不出货。
这类错误在游戏里只有一行容易被日志刷掉的报错，所以用一个离线脚本兜住。

判定口径（不启动游戏）：
  * synthesis:*  → 仓库里 models/item/<path>.json 或 models/block/<path>.json + blockstates/<path>.json 存在
  * create:*     → Create jar 里 assets/create/models/item/<path>.json 或 models/block/<path>.json 存在
  * minecraft:*  → neoforge client-extra resources jar 里 assets/minecraft/models/item/<path>.json
                   或 models/block/<path>.json 存在
只检查「物品槽」里的字符串：item / id / result / transitional_item / ingredient(字符串) 等键，
以及 ingredients 里既不是流体也不是标签的写法。
"""
import glob
import io
import json
import os
import sys
import zipfile

REPO = r"D:\MC备份\开发\机械动力：合成与分解\synthesis"
ASSETS = os.path.join(REPO, "src", "main", "resources", "assets", "synthesis")
DATA = os.path.join(REPO, "src", "main", "resources", "data")
ARTIFACTS = os.path.join(REPO, "build", "moddev", "artifacts")
GRADLE = r"C:\Users\at200\.gradle\caches\modules-2\files-2.1"

ITEM_KEY_HINTS = ("item", "id", "result", "transitional_item", "ingredient", "output", "input", "base", "results")


def find_jars():
    create_jars = [p for p in glob.glob(os.path.join(GRADLE, "**", "create-*slim.jar"), recursive=True)
                   if "sources" not in p]
    extra = [p for p in glob.glob(os.path.join(ARTIFACTS, "*client-extra*.jar"))]
    return (create_jars[0] if create_jars else None,
            extra[0] if extra else None)


def ids_from_jar(jar, namespace):
    """jar 里 models/item 与 models/block 的文件名 → 物品 id 集合（方块物品与普通物品同一命名空间）。"""
    out = set()
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            prefix = f"assets/{namespace}/models/"
            if n.startswith(prefix + "item/") and n.endswith(".json"):
                out.add(namespace + ":" + n[len(prefix) + 5:-5])
            elif n.startswith(prefix + "block/") and n.endswith(".json"):
                out.add(namespace + ":" + n[len(prefix) + 6:-5])
    return out


def local_ids(namespace):
    out = set()
    for sub in ("item", "block"):
        for p in glob.glob(os.path.join(ASSETS, "models", sub, "*.json")):
            out.add(namespace + ":" + os.path.basename(p)[:-5])
    return out


def walk(node, key, found, parent=None):
    if isinstance(node, dict):
        # 带 amount 的 {id, amount} 是流体（FluidStack），不是物品
        is_fluid_entry = ("amount" in node) or ("fluid" in node)
        for k, v in node.items():
            if isinstance(v, str) and ":" in v and k in ITEM_KEY_HINTS:
                if is_fluid_entry and k in ("id", "result", "results"):
                    continue
                # 排除流体 / 标签 / 类型判断等
                if any(t in v for t in ("#", "fluid", "tag")) or v.startswith(("c:", "neoforge:")):
                    continue
                if v.startswith(("minecraft:", "create:", "synthesis:")):
                    found.add((v, key))
            walk(v, k, found, node)
    elif isinstance(node, list):
        for v in node:
            walk(v, key, found, parent)


def main():
    create_jar, extra_jar = find_jars()
    known = local_ids("synthesis")
    if create_jar:
        known |= ids_from_jar(create_jar, "create")
    if extra_jar:
        known |= ids_from_jar(extra_jar, "minecraft")

    missing = {}
    checked = 0
    for p in glob.glob(os.path.join(DATA, "**", "*.json"), recursive=True):
        try:
            d = json.loads(io.open(p, encoding="utf-8").read())
        except Exception:
            continue
        found = set()
        walk(d, None, found)
        for item_id, key in found:
            ns = item_id.split(":")[0]
            if ns == "synthesis" and item_id not in known:
                missing.setdefault(item_id, []).append((os.path.relpath(p, REPO), key))
            elif ns in ("create", "minecraft") and item_id not in known:
                missing.setdefault(item_id, []).append((os.path.relpath(p, REPO), key))
            checked += 1

    print(f"引用检查：{checked} 处，未知 id：{len(missing)}")
    for item_id, where in sorted(missing.items()):
        print(f"  ✗ {item_id}")
        for f, k in where[:3]:
            print(f"      {f}  (键: {k})")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
