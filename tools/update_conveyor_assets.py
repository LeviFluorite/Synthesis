"""重建粘性传送带模型/方块状态（对齐 Create 皮带贴图与高度），补语言。"""
import json, os

A = r'D:\MC备份\开发\机械动力：合成与分解\synthesis\src\main\resources\assets\synthesis'
MB = os.path.join(A, 'models', 'block')
BS = os.path.join(A, 'blockstates')
LANG = os.path.join(A, 'lang')

def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write('\n')
    json.loads(open(path, encoding='utf-8').read())  # 校验

# ===== 水平带模型：带面 y 10~14（对齐 Create 皮带高度），贴图用 Create 皮带 =====
write(os.path.join(MB, 'sticky_conveyor.json'), {
    "parent": "minecraft:block/block",
    "textures": {
        "belt": "create:block/belt",
        "particle": "create:block/belt"
    },
    "elements": [{
        "from": [0, 10, 0], "to": [16, 14, 16],
        "faces": {
            "up":    {"texture": "#belt"},
            "down":  {"texture": "#belt"},
            "north": {"texture": "#belt"},
            "south": {"texture": "#belt"},
            "west":  {"texture": "#belt"},
            "east":  {"texture": "#belt"}
        }
    }]
})

# ===== 竖直带模型 =====
write(os.path.join(MB, 'sticky_conveyor_vertical.json'), {
    "parent": "minecraft:block/block",
    "textures": {
        "belt": "create:block/belt",
        "particle": "create:block/belt"
    },
    "elements": [{
        "from": [6, 0, 6], "to": [10, 16, 10],
        "faces": {
            "up":    {"texture": "#belt"},
            "down":  {"texture": "#belt"},
            "north": {"texture": "#belt"},
            "south": {"texture": "#belt"},
            "west":  {"texture": "#belt"},
            "east":  {"texture": "#belt"}
        }
    }]
})

# ===== 方块状态：facing(6) × shafted(2)，SHAFTED 只影响 BER 不换模型 =====
variants = {}
rot = {"north": 0, "east": 90, "south": 180, "west": 270}
for d in ("north", "east", "south", "west"):
    for s in ("false", "true"):
        variants[f"facing={d},shafted={s}"] = {"model": "synthesis:block/sticky_conveyor", "y": rot[d]}
for s in ("false", "true"):
    variants[f"facing=up,shafted={s}"] = {"model": "synthesis:block/sticky_conveyor_vertical"}
    variants[f"facing=down,shafted={s}"] = {"model": "synthesis:block/sticky_conveyor_vertical", "x": 180}
write(os.path.join(BS, 'sticky_conveyor.json'), {"variants": variants})

# ===== 语言 =====
zh = {
    "msg.synthesis.conveyor.select": "已选择起点传动杆",
    "msg.synthesis.conveyor.cancel": "已取消选择",
    "msg.synthesis.conveyor.built": "粘性传送带已铺设（%s 段）",
    "msg.synthesis.conveyor.need_shaft": "请先对准一根传动杆",
    "msg.synthesis.conveyor.need_shaft_end": "请对准另一端的传动杆",
    "msg.synthesis.conveyor.first_gone": "起点传动杆已消失",
    "msg.synthesis.conveyor.not_same_axis": "两根传动杆不在同一轴上",
    "msg.synthesis.conveyor.not_collinear": "两根传动杆不在同一直线上",
    "msg.synthesis.conveyor.too_close": "两根传动杆之间没有空间",
    "msg.synthesis.conveyor.too_far": "距离太远（最多 %s 段）",
    "msg.synthesis.conveyor.blocked": "路径被阻挡：%s",
}
en = {
    "msg.synthesis.conveyor.select": "Start shaft selected",
    "msg.synthesis.conveyor.cancel": "Selection cancelled",
    "msg.synthesis.conveyor.built": "Sticky conveyor placed (%s segments)",
    "msg.synthesis.conveyor.need_shaft": "Aim at a shaft first",
    "msg.synthesis.conveyor.need_shaft_end": "Aim at the shaft on the other end",
    "msg.synthesis.conveyor.first_gone": "The start shaft is gone",
    "msg.synthesis.conveyor.not_same_axis": "The two shafts are not on the same axis",
    "msg.synthesis.conveyor.not_collinear": "The two shafts are not aligned",
    "msg.synthesis.conveyor.too_close": "No space between the two shafts",
    "msg.synthesis.conveyor.too_far": "Too far away (max %s segments)",
    "msg.synthesis.conveyor.blocked": "Path blocked at: %s",
}
for fname, add in (("zh_cn.json", zh), ("en_us.json", en)):
    p = os.path.join(LANG, fname)
    text = open(p, encoding='utf-8').read()
    idx = text.rfind('}')
    head = text[:idx].rstrip()
    result = head + ",\n\n" + json.dumps(add, ensure_ascii=False, indent=2)[2:-2].replace('", "', '",\n  "') + "\n}\n"
    # 上面替换缩进比较脆，改用手动拼接
    lines = [f'  "{k}": {json.dumps(v, ensure_ascii=False)}' for k, v in add.items()]
    result = head + ",\n" + ",\n".join(lines) + "\n}\n"
    open(p, 'w', encoding='utf-8', newline='\n').write(result)
    json.loads(open(p, encoding='utf-8').read())
    print(fname, 'OK')

print('模型/方块状态/语言 完成')
