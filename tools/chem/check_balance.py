#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
无机反应配方的原子守恒审计（口径：docs/化学计量规范.md + docs/流体摩尔表.md）。

换算（基准 B：1 桶 = 1 L = 1000 mB，即 1 mB = 1 mL）：
  - 气体：1 mol = 22,400 mB → 1000/22400 ≈ 0.0446429 mmol/mB（1 桶气体 = 0.0446 mol）
  - 水：1 mol = 18 mB → 55.5556 mmol/mB（1 桶水 = 55.56 mol）
  - 溶液：mmol/mB = 该溶液 mol/L 数值（盐水 5.4、NaOH 9、盐酸 12、硝酸 14.4、漂白液 14.8）
  - 物品：1 个 = 1 mol = 1000 mmol
换算表在 tools/chem/formulas.json 的 "_mmol_per_mB" 里。

容差：每个元素 ±2%（相对进出口较大者），用于吸收“mB = round(mol × 1000/molPerBucket)”的取整误差。

电解槽只有 1 个输入罐 + 2 个产物罐，有些参与者写不进 recipe JSON（盐水自带的水、H₂ 副产），
在 ADJUST 里显式声明后参与审计，输出里会注明。

用法：python tools/chem/check_balance.py [--all]
  --all  连有机/工艺配方也打印（默认只审计无机类型）
"""
import json
import os
import sys

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RECIPE_DIR = os.path.join(ROOT, "src", "main", "resources", "data", "synthesis", "recipe")
CHEM_DIR = os.path.dirname(os.path.abspath(__file__))

_RAW_FORMULAS = json.load(open(os.path.join(CHEM_DIR, "formulas.json"), encoding="utf-8"))
FORMULAS = {k: v for k, v in _RAW_FORMULAS.items() if not k.startswith("_")}
MMOL_PER_MB = _RAW_FORMULAS.get("_mmol_per_mB", {})

INORGANIC_TYPES = {"synthesis:electrolysis", "synthesis:reactor"}
TOLERANCE = 0.02  # 每个元素允许 ±2%（相对进出口较大者）

# 无法写进配方 JSON 的参与者（相对 RECIPE_DIR 的路径，正斜杠）：
#   electrolysis/brine.json —— 盐水是 NaCl 溶液，电解消耗的是溶液里自带的水；电解槽没有第 3 个产物位放 H₂。
ADJUST = {
    "electrolysis/brine.json": {
        "extra_inputs": [
            {"fluid": "minecraft:water", "amount": 9},  # 0.5 mol H2O，随盐水带入并参与电解
        ],
        "omitted_outputs": [
            {"fluid": "synthesis:hydrogen", "amount": 5600},  # 0.25 mol H2，无产物位，按约定省略
        ],
    },
}


def comp_of(stack):
    """返回 {元素: mmol 量}；未知物质返回 None。"""
    if not isinstance(stack, dict):
        return None
    if "fluid" in stack:
        fid = stack["fluid"]
        formula = FORMULAS.get(fid)
        rate = MMOL_PER_MB.get(fid)
        if formula is None or rate is None:
            return None
        # amount(mB) × mmol每mB = 分子 mmol；再乘每个分子的原子数
        base = float(stack.get("amount", 1000)) * float(rate)
        return {e: v * base for e, v in formula.items()}
    if "item" in stack:
        iid = stack["item"]
        formula = FORMULAS.get(iid)
        if formula is None:
            return None
        base = float(stack.get("count", 1)) * 1000.0
        return {e: v * base for e, v in formula.items()}
    return None


def merge(dst, src):
    if src is None:
        return False
    for e, v in src.items():
        dst[e] = dst.get(e, 0.0) + v
    return True


def as_list(v):
    return v if isinstance(v, list) else [v]


def collect(recipe):
    """返回 (输入组成, 输出组成, 未知物质列表)。"""
    inp, out, unknown = {}, {}, []

    def add(target, s):
        c = comp_of(s)
        if c is None:
            unknown.append(str(s)[:70])
        else:
            merge(target, c)

    for key in ("input_fluids", "input_fluids_list"):
        v = recipe.get(key)
        if v:
            for s in as_list(v):
                add(inp, s)
    v = recipe.get("input_fluid")
    if v:
        add(inp, v)
    v = recipe.get("input")
    if isinstance(v, dict):
        add(inp, v)
    # 物品输入（catalyst 不计入守恒：催化剂不消耗）
    for key in ("input_item", "input_items", "ingredient", "ingredients"):
        v = recipe.get(key)
        if not v:
            continue
        for s in as_list(v):
            if isinstance(s, dict):
                s2 = dict(s)
                if "id" in s2 and "item" not in s2:
                    s2["item"] = s2.pop("id")
                add(inp, s2)

    for key in ("output_fluids", "outputs", "results"):
        v = recipe.get(key)
        if v:
            for s in as_list(v):
                add(out, s)
    v = recipe.get("output")
    if isinstance(v, dict):
        add(out, v)
    for key in ("output_item", "output_items", "result"):
        v = recipe.get(key)
        if not v:
            continue
        for s in as_list(v):
            if isinstance(s, dict):
                s2 = dict(s)
                if "id" in s2 and "item" not in s2:
                    s2["item"] = s2.pop("id")
                add(out, s2)
    return inp, out, unknown


def balanced(a, b):
    """返回 (是否守恒, 所有元素, 超差元素: {元素: (进, 出)})。"""
    keys = set(a) | set(b)
    diffs = {}
    for k in keys:
        x, y = a.get(k, 0.0), b.get(k, 0.0)
        allowed = max(TOLERANCE * max(abs(x), abs(y)), 1.0)
        if abs(x - y) > allowed:
            diffs[k] = (x, y)
    return not diffs, keys, diffs


def main():
    show_all = "--all" in sys.argv
    files = []
    for dirpath, _, filenames in os.walk(RECIPE_DIR):
        for fn in filenames:
            if fn.endswith(".json"):
                files.append(os.path.join(dirpath, fn))

    rows = []
    for path in sorted(files):
        try:
            recipe = json.load(open(path, encoding="utf-8"))
        except Exception as e:
            print("BAD JSON:", path, e)
            continue
        t = recipe.get("type", "")
        if not show_all and t not in INORGANIC_TYPES:
            continue
        rel = os.path.relpath(path, RECIPE_DIR).replace(os.sep, "/")
        inp, out, unknown = collect(recipe)
        notes = []
        adj = ADJUST.get(rel, {})
        for s in adj.get("extra_inputs", []):
            if comp_of(s) is None:
                unknown.append("(隐含输入) " + str(s)[:60])
            else:
                merge(inp, comp_of(s))
                notes.append("隐含输入")
        for s in adj.get("omitted_outputs", []):
            if comp_of(s) is None:
                unknown.append("(省略输出) " + str(s)[:60])
            else:
                merge(out, comp_of(s))
                notes.append("省略产物")
        if not inp and not out:
            continue
        ok, keys, diffs = balanced(inp, out)
        rows.append((rel, t, ok, inp, out, unknown, notes, diffs))

    bad = 0
    for rel, t, ok, inp, out, unknown, notes, diffs in rows:
        if unknown:
            print(f"[跳过] {rel}  未知物质: {', '.join(unknown[:3])}")
            continue
        extra = ("（审计含 " + "、".join(sorted(set(notes))) + "）") if notes else ""
        if ok:
            print(f"[守恒] {rel}{extra}")
        else:
            bad += 1
            print(f"[不守恒] {rel}{extra}")
            for e in sorted(diffs):
                a, b = diffs[e]
                rel_err = abs(a - b) / max(abs(a), abs(b)) * 100.0
                print(f"     {e}: 进 {a:g} mmol / 出 {b:g} mmol（差 {rel_err:.2f}%）")
    print(f"\n合计 {len(rows)} 条，不守恒 {bad} 条（容差 ±{TOLERANCE * 100:.0f}%/元素）。")


if __name__ == "__main__":
    main()
