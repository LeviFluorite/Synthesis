# 机械动力：化合与分解 (Create: Synthesis)

> 一个基于 [Create](https://github.com/Creators-of-Create/Create) 的化学工业附属模组 —— 石油化工、氯碱工业、合成氨、粘胶纤维。

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-4c9f38)
![NeoForge](https://img.shields.io/badge/NeoForge-21.1.234-e8a33d)
![Create](https://img.shields.io/badge/Create-6.0.10--280-9b59b6)
![License](https://img.shields.io/badge/License-MIT-blue)

---

## 内容

### 石油化工
- **油砂矿**：世界生成，粉碎后得到原油与砂石粉
- **液化塔**：气体 ↔ 液体（液化空气、液化石油气、液化乙烯、液化煤气……）
- **分馏塔**：多层分馏，一层一种产物
  - 原油 → 重质油 / 轻质油 / 石脑油 / 煤油 / 柴油 / 汽油 / 蜡油 / 沥青 / 石油气
  - 煤化工 → 粗煤气 / 煤焦油 / 煤气 / 水煤气
  - 空气分离 → 氧气 / 氮气
- **衍生品**：干冰、石蜡、焦炭、铁粉、煤油灯、集气瓶

### 氯碱工业
- **电解槽 + 电解器**（隔一格空气放置，通电时会放电打雷）
- 盐水 → 氯气 + 烧碱溶液 + 氢气
- 盐酸、漂白液、盐 → 延伸出聚乙烯片、超级胶水等

### 反应釜（v3 搭法）
- **搭法**：先用 **Create 普通流体储罐** 堆成外框（宽 1..3 × 高 1..4），再手持 **「反应器控制器」** 右键储罐 → 整座储罐原地转换为多方块反应器（每格消耗 1 个控制器，创造模式不消耗；储罐里原有的流体会保留进反应器输入罐）
- **规模**：**1×1×1 = 实验室级**，**2×2×2 起 = 工业级**
- **动力**：传动轴不再插在反应器本体上 —— 在**外壁**贴一个 **「加压阀」**（手持加压阀右键反应器外壁），再给阀的朝外面接传动轴；阀的转速即结构转速，决定处理时长与压力等级（贴多个阀时取绝对值最大者）
- **热源**：反应器**底面下方一层**的 Create 热源按列累加（`BoilerHeater` 接口，如**普通 / 超级燃烧室**）；用燃烧室的**数量**调控热等级 —— 主动热累计 ≥1 = 加热，≥2 = 过热
- **容量随结构放大**：内置 2 个输入罐 + 2 个产物罐 + 3 个物品槽，每罐容量 = `min(64000 mB, 4000 × 方块数)`
- **任意面可输入输出**：整结构任意一格 / 任意一面都等价于控制器（controller 由结构自动推导）
- 配方由转速决定处理速度，支持催化剂（如搅拌子，有耐久）
- 已有配方：盐、糖、碘粒、氨、水煤气、盐酸、漂白、中和、尿素等

### 粘胶纤维
- 纤维素 → 粘胶 → 人造粘液球
- 硝化纤维素、涂胶玻璃瓶、涂胶聚乙烯片

### 传送带
- **序列组装**：投入聚乙烯片 → 注液（粘胶）→ 冲压 → 产出 Create 原版传送带

### 注射器
- **装配**：置物台上放铁粒，机械手手持聚乙烯片装配 → 注射器
- **装填**：可装**任意流体** —— 注液机灌注，或用注射器右键另一只手里的药水瓶（一瓶 = 250 mB = 满针）；容量 250 mB，不混装
- **外观**：筒身透明处按**实际流体的 still 贴图与颜色**渲染，装什么就看得见什么
- **注射**：右键对自己注射，注射后变回空针、针体可反复使用
  - **药水**：效果**时长 ×1.5、等级 +1**
  - **牛奶**：清除身上所有效果
  - **其它流体**：仅消耗，无效果

---

## 依赖

| 组件 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.234+ |
| Create | 6.0.10-280 |
| JEI | 19.21.0.243（可选，用于查看配方） |

## 安装

1. 安装 Minecraft 1.21.1 + NeoForge 21.1.234
2. 将 [Create 6.0.10](https://modrinth.com/mod/create) 放入 `mods/`
3. 将本模组的 `synthesis-<版本>.jar` 放入 `mods/`
4. JEI 可选

## 从源码构建

需要 JDK 21。

```bash
./gradlew build        # 产物：build/libs/synthesis-<版本>.jar
./gradlew runClient    # 启动开发环境客户端
./gradlew runServer    # 启动开发环境服务端
```

> 首次构建需联网下载 NeoForge / Create / JEI 依赖。
> 本机专属设置（JDK 路径、代理等）请写入 `~/.gradle/gradle.properties`，不要提交到仓库。

## 许可证

- **代码**（`*.java`）：[MIT](LICENSE)
- **素材**（`src/main/resources/assets/`，贴图 / 模型 / 语言文件）：[CC BY-NC 4.0](LICENSE.md)
- 本模组为 Create 的附属模组，感谢 Create 团队（MIT）与其公开的 API。

## 开发状态

- [x] 石油化工（液化 / 分馏 / 煤化工 / 空分）
- [x] 氯碱工业（电解槽 + 电解器）
- [x] 反应釜（多方块，热源 + 压力 + 催化剂）
- [x] 粘胶纤维与传送带配方（聚乙烯片 + 粘胶 → Create 传送带）
- [ ] 有机合成与仪器系统（样品瓶、质谱仪、核磁共振氢谱仪、研究日志）

---

## English

**Create: Synthesis** is a chemistry-industry addon for [Create](https://github.com/Creators-of-Create/Create) on Minecraft 1.21.1 (NeoForge).
It adds petrochemistry (liquefier, multi-layer distillation column, coal chemistry, air separation), the chlor-alkali industry (electrolysis cell + electrolyzer), a multiblock reactor built by right-clicking a stock Create fluid tank with the **Reactor Controller** item (1×1×1 lab-scale up to 3×3×4 industrial, rotation fed through an external **Pressure Valve**, heat from burners under the base), and a viscose chain with a sticky conveyor belt.

Code is MIT-licensed; assets are CC BY-NC 4.0. Build with JDK 21 via `./gradlew build`.
