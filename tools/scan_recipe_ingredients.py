"""扫描模组数据包中"裸字符串原料"问题（1.21.1 要求 {"item": "..."} 对象形式）。"""
import json, os, glob, re

ROOT = r'D:\MC备份\开发\机械动力：合成与分解\synthesis\src\main\resources\data'
INGREDIENT_KEYS = {
    'ingredients', 'ingredient', 'input_item', 'catalyst', 'key',
    'transitional_item', 'results', 'result'
}

def walk(node, path, file, issues):
    if isinstance(node, dict):
        for k, v in node.items():
            if k in ('input_item', 'catalyst', 'ingredient') and isinstance(v, str):
                issues.append((file, path + '.' + k, v))
            elif k == 'ingredients' and isinstance(v, list):
                for i, e in enumerate(v):
                    if isinstance(e, str):
                        issues.append((file, f'{path}.ingredients[{i}]', e))
                    else:
                        walk(e, f'{path}.ingredients[{i}]', file, issues)
            elif k == 'key' and isinstance(v, dict):
                for kk, vv in v.items():
                    if isinstance(vv, str):
                        issues.append((file, f'{path}.key.{kk}', vv))
                    elif isinstance(vv, list):
                        for i, e in enumerate(vv):
                            if isinstance(e, str):
                                issues.append((file, f'{path}.key.{kk}[{i}]', e))
            else:
                walk(v, path + '.' + k, file, issues)
    elif isinstance(node, list):
        for i, e in enumerate(node):
            walk(e, f'{path}[{i}]', file, issues)

issues = []
files = glob.glob(os.path.join(ROOT, '**', '*.json'), recursive=True)
for f in files:
    try:
        d = json.loads(open(f, encoding='utf-8').read())
    except Exception as e:
        issues.append((f, '<解析失败>', str(e)))
        continue
    walk(d, '', f, issues)

print(f'扫描 {len(files)} 个数据文件，发现 {len(issues)} 处裸字符串原料：')
for f, path, v in issues:
    print(' -', os.path.relpath(f, ROOT), '|', path, '=', v)
