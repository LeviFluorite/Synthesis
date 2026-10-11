"""重建 6 条使用物品原料的反应釜配方（1.21.1 要求的 {"item": ...} 对象形式）。"""
import json, os

ROOT = r'D:\MC备份\开发\机械动力：合成与分解\synthesis\src\main\resources\data\synthesis\recipe\reactor'

recipes = {
    # 氨合成：氢 + 氮，铁粉催化，超级加热 + 高压
    'ammonia_synthesis.json': {
        "type": "synthesis:reactor",
        "input_fluids": [
            {"fluid": "synthesis:hydrogen", "amount": 500},
            {"fluid": "synthesis:nitrogen", "amount": 250},
        ],
        "catalyst": {"item": "synthesis:iron_dust"},
        "min_heat": "seething",
        "min_pressure": "high_pressure",
        "output_fluids": [{"fluid": "synthesis:ammonia", "amount": 250}],
        "processing_time": 150,
    },
    # 碘粒：干海带 ×16，普通加热
    'iodine_pellet.json': {
        "type": "synthesis:reactor",
        "input_item": {"item": "minecraft:dried_kelp"},
        "input_count": 16,
        "min_heat": "kindled",
        "output_item": {"item": "synthesis:iodine_pellet", "count": 1},
        "processing_time": 300,
    },
    # 盐：水 100mB + 搅拌子（耗 1 耐久）
    'salt_from_water.json': {
        "type": "synthesis:reactor",
        "input_fluids": [{"fluid": "minecraft:water", "amount": 100}],
        "catalyst": {"item": "synthesis:stirring_rod"},
        "catalyst_damage": 1,
        "output_item": {"item": "synthesis:salt", "count": 1},
        "processing_time": 40,
    },
    # 糖：纤维素 + 水 + 盐酸（消耗），加压
    'sugar_from_cellulose.json': {
        "type": "synthesis:reactor",
        "input_item": {"item": "synthesis:cellulose"},
        "input_count": 1,
        "input_fluids": [
            {"fluid": "minecraft:water", "amount": 250},
            {"fluid": "synthesis:hydrochloric_acid", "amount": 250},
        ],
        "min_pressure": "pressurized",
        "output_item": {"item": "minecraft:sugar", "count": 4},
        "processing_time": 200,
    },
    # 水煤气：焦炭 + 水，超级加热 + 加压
    'water_gas.json': {
        "type": "synthesis:reactor",
        "input_item": {"item": "synthesis:coke"},
        "input_count": 1,
        "input_fluids": [{"fluid": "minecraft:water", "amount": 250}],
        "min_heat": "seething",
        "min_pressure": "pressurized",
        "output_fluids": [{"fluid": "synthesis:water_gas", "amount": 500}],
        "processing_time": 100,
    },
    # 水煤气变换：焦炭 + 水煤气 → 氢气 + 二氧化碳
    'water_gas_shift.json': {
        "type": "synthesis:reactor",
        "input_item": {"item": "synthesis:coke"},
        "input_count": 1,
        "input_fluids": [{"fluid": "synthesis:water_gas", "amount": 500}],
        "min_heat": "seething",
        "output_fluids": [
            {"fluid": "synthesis:hydrogen", "amount": 400},
            {"fluid": "synthesis:carbon_dioxide", "amount": 400},
        ],
        "processing_time": 100,
    },
}

for name, data in recipes.items():
    path = os.path.join(ROOT, name)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write('\n')
    # 立即回读验证
    reloaded = json.loads(open(path, encoding='utf-8').read())
    print('OK', name, '| item fields:',
          [k for k in reloaded if k in ('input_item', 'catalyst')])
