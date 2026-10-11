# Create: Synthesis — 贴图规格文档

> 所有贴图均为 16×16 像素 PNG 格式，除非特别说明。

---

## 一、颜色参考

| 色名 | HEX | 用途 |
|------|-----|------|
| 油砂棕 | `#4A3728` | 油砂矿主色 |
| 原油黑 | `#1A1A0A` | 原油流体、油渍 |
| 沥青黑 | `#2D2010` | 深色油斑 |
| 钢铁灰 | `#6B6B6B` | 机器外壳 |
| 管道蓝 | `#3B6EA5` | 流体管道/接口 |
| 蒸汽白 | `#E8E8E8` | 蒸汽流体 |
| 盐白 | `#F0F0E8` | 盐矿 |
| 氯气绿 | `#C8D84C` | 氯气流体 |
| 烧碱白 | `#F5F5EE` | 烧碱 |

---

## 二、Phase 1 贴图清单

### 1. block/oil_sand_ore.png — 油砂矿

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 是（cube_all） |
| 参考 | 原版沙子的颗粒感，混合深色油渍 |
| 风格建议 | #4A3728 底色 + 随机散布的 #1A1A0A 斑点 + 少量 #2D2010 深色条纹。比普通沙子暗很多，看起来"湿"且有油光感 |
| 用途 | 方块全部六个面 |

**参考图**：想象沙子被原油浸透后的颜色——深棕近黑，有油腻的质感。

### 2. block/displacement_controller_front.png — 注水置换控制器（正面）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（独立面） |
| 风格建议 | 正面是机器面板，有一个流体输入接口（蓝色管道口）+ 一个矿石输入槽。机械感，参考 Create 的 Crushing Wheel 的钣金风格 |

### 3. block/displacement_controller_side.png — 注水置换控制器（侧面）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（独立面） |
| 风格建议 | 侧面有 Create 风格的齿轮/传动结构，铆钉装饰，金属灰色 |

### 4. block/displacement_controller_top.png — 注水置换控制器（顶面）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（独立面） |
| 风格建议 | 顶部有矿石投料口，类似漏斗口但更工业风 |

### 5. block/displacement_controller_bottom.png — 注水置换控制器（底面）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（独立面） |
| 风格建议 | 底面有排渣口，简单的金属板 |

### 6. fluid/crude_oil_still.png — 原油流体（静止）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 是（流体贴图会被平铺） |
| 风格建议 | 纯深棕色 #3A2A1A，略微不均匀的色块模拟油面质感，比水粘稠的外观 |

### 7. fluid/crude_oil_flow.png — 原油流体（流动）

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 是 |
| 风格建议 | 与静止类似但有色差偏移，模拟流动时的搅动纹理 |

### 8. item/crude_oil_bucket.png — 原油桶

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（物品图标） |
| 风格建议 | 原版水桶改色。桶身不变，桶内液体改为深棕色 |

### 9. item/crushed_tailings.png — 砂石粉

| 属性 | 值 |
|------|-----|
| 尺寸 | 16×16 |
| 是否拼接 | 否（物品图标） |
| 风格建议 | 浅灰色的沙砾颗粒，比原版沙子更粗糙 |

---

## 三、贴图文件位置

所有贴图放在 `src/main/resources/assets/synthesis/textures/` 下，按类别分目录：

```
textures/
├── block/          # 方块贴图
│   ├── oil_sand_ore.png
│   ├── displacement_controller_front.png
│   ├── displacement_controller_side.png
│   ├── displacement_controller_top.png
│   └── displacement_controller_bottom.png
├── fluid/          # 流体贴图
│   ├── crude_oil_still.png
│   └── crude_oil_flow.png
└── item/           # 物品贴图
    ├── crude_oil_bucket.png
    └── crushed_tailings.png
```

---

## 四、注意事项

1. **像素对齐**：Minecraft 方块模型纹理以 16×16 为单位，像素边缘对齐
2. **可拼接**：block/fluid 类贴图需要 tileable（四方连续），左右/上下拼接无缝隙
3. **色彩空间**：sRGB，PNG-32（带 alpha 通道）
4. **风格统一**：尽量靠近 Create 的视觉语言——工业风、暖色调、有机械细节
5. **尺寸是死的**：所有贴图严格 16×16。不要画成 32×32 或更大
6. **有光感**：原版 Minecraft 的方块大多有"顶亮侧暗"的 shading 暗示，顶部略亮，底部略暗

---

## 五、当前急用

目前最急需的是 **oil_sand_ore.png** 和 **crude_oil_still.png** / **crude_oil_flow.png**，因为马上要写油砂矿方块和原油流体。

画好之后放进对应目录，告诉我，我写几行代码让它显示出来。
