# 注射器通用流体化 + 自定义物品渲染 —— 设计与实现规格

> 目标版本：Minecraft 1.21.1 / NeoForge 21.1.234 / Create 6.0.10-280 / Java 21
> 本文是**可直接照着写代码**的规格：类名、方法签名、资源 JSON、坐标常量、迁移逻辑都在里面。
> **文中每一个 API 都在本仓库实际依赖的 jar 里用 `javap` / sources jar 核对过**（核对命令原文见 §1.1，自行复核方法见 §15），不凭记忆。
> 本文只描述设计，**不修改任何代码/资源**。

---

## 0. 变更速览

| # | 项 | 现状（1.0.68） | 变更后 |
|---|----|----------------|--------|
| 1 | 存储 | `DataComponents.POTION_CONTENTS` + `CUSTOM_DATA.PotionAmount` | **自定义组件** `synthesis:syringe_fluid`（`DataComponentType<SimpleFluidContent>`） |
| 2 | 能装什么 | 只有 `create:potion` | **任意流体**（`Capability.FluidHandler.ITEM` 全开） |
| 3 | 容量 | 250 mB | 250 mB（不变，1 瓶药水 = 1 满针） |
| 4 | 外观 | 物品模型 switch：`synthesis:filled` 谓词 + `syringe_filled.json` | **BEWLR 自绘**：筒身窗口里画**该流体自己的 still 贴图 + tint 色** |
| 5 | 注射 | 药水效果 ×1.5 / 等级+1 | 药水（同上）；**牛奶 → 清除全部效果**；**其它流体 → 只消耗 + 音效** |
| 6 | tooltip | 写死“药水 250/250 mB” | `流体名 250/250 mB`（药水额外列效果行） |
| 7 | 删除 | — | `syringe_filled.json`、`syringe_liquid.png`、`synthesis:filled` 谓词、`RegisterColorHandlersEvent.Item` 染色 |

> 旧存档（只有 `POTION_CONTENTS` 的针）**不崩**：读取时自动转成 `create:potion` 流体并写回新组件（§10）。
>
> **与 `docs/syringe.md` 的关系**：那份文档是 1.0.68 的实现规格，本文**只覆盖被本需求改动的部分**
> ——其 §3（两个组件）、§5（只收药水的流体能力）、§8.5（tooltip 文案）、§10.3~§10.4（模型 switch / 备选方案）、
> §13 第 2/3/9/10 条（自测）**均已作废，以本文为准**；其余（注册、配方、交互、冷却等）不变。

---

## 1. API 核对（真实签名，附核对命令）

### 1.1 核对用的 jar 与命令

```powershell
# 合并后的 MC+NeoForge（moddev 生成，编译期真实依赖）
$jar = "D:/MC备份/开发/机械动力：合成与分解/synthesis/build/moddev/artifacts/neoforge-21.1.234-merged.jar"
# NeoForge 官方 sources jar（同一套 artifact）
$src = "D:/MC备份/开发/机械动力：合成与分解/synthesis/build/moddev/artifacts/neoforge-21.1.234-sources.jar"
# Create
$cjar = "$env:USERPROFILE/.gradle/caches/modules-2/files-2.1/com.simibubi.create/create-1.21.1/6.0.10-280/92471e8fc5ed4e3c2279001d77ebcec6fd38bcab/create-1.21.1-6.0.10-280-slim.jar"
$javap = "C:/Users/at200/java/jdk-21.0.2/bin/javap.exe"

& $javap -p -classpath $jar net.neoforged.neoforge.fluids.SimpleFluidContent
& $javap -p -classpath $jar "net.neoforged.neoforge.registries.DeferredRegister`$DataComponents"
& $javap -p -classpath $jar "net.minecraft.core.component.DataComponentType`$Builder"
& $javap -p -classpath $jar net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions
& $javap -p -classpath $jar net.neoforged.neoforge.client.extensions.common.IClientItemExtensions
& $javap -p -classpath $jar net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
& $javap -p -classpath $jar net.minecraft.client.renderer.entity.ItemRenderer
& $javap -p -classpath $jar net.neoforged.neoforge.client.model.BakedModelWrapper
& $javap -p -classpath $jar net.neoforged.neoforge.client.event.ModelEvent`$ModifyBakingResult
& $javap -p -classpath "$cjar;$jar" "com.simibubi.create.content.fluids.potion.PotionFluid`$BottleType"
```

### 1.2 结论表（只列本文用到的）

| API | 真实签名（javap 原文摘录） | 用途 |
|-----|--------------------------|------|
| `SimpleFluidContent` | `implements DataComponentHolder`；`public static final SimpleFluidContent EMPTY` / `CODEC` / `STREAM_CODEC`；`public static SimpleFluidContent copyOf(FluidStack)`；`public FluidStack copy()`；`public boolean isEmpty()`；`public Holder<Fluid> getFluidHolder()`；`public int getAmount()`；`public Fluid getFluid()`；`public FluidType getFluidType()`；`public boolean isSameFluidSameComponents(FluidStack)` | 组件载荷 |
| `SimpleFluidContent.CODEC` | `Codec<SimpleFluidContent>`（= `FluidStack.OPTIONAL_CODEC.xmap(...)`，**含 DataComponentPatch**） | 持久化 |
| `SimpleFluidContent.STREAM_CODEC` | `StreamCodec<RegistryFriendlyByteBuf, SimpleFluidContent>` | 网络同步 |
| `DeferredRegister.DataComponents` | `extends DeferredRegister<DataComponentType<?>>`；`public <D> DeferredHolder<DataComponentType<?>, DataComponentType<D>> registerComponentType(String, UnaryOperator<DataComponentType.Builder<D>>)` | 注册组件 |
| `DeferredRegister.createDataComponents` | `public static DeferredRegister$DataComponents createDataComponents(String modId)`（另有 `(ResourceKey<Registry<DataComponentType<?>>>, String)` 重载） | 造注册器 |
| `DataComponentType.Builder<T>` | `public Builder<T> persistent(Codec<T>)`；`public Builder<T> networkSynchronized(StreamCodec<? super RegistryFriendlyByteBuf, T>)`；`public DataComponentType<T> build()` | builder 三连 |
| `IClientItemExtensions` | `public default BlockEntityWithoutLevelRenderer getCustomRenderer()` | 挂自定义渲染器 |
| `IClientFluidTypeExtensions` | `static IClientFluidTypeExtensions of(Fluid)` / `of(FluidState)` / `of(FluidType)`；`default ResourceLocation getStillTexture(FluidStack)`；`default int getTintColor(FluidStack)` | 取 sprite 引用与颜色 |
| `BlockEntityWithoutLevelRenderer` | `public void renderByItem(ItemStack, ItemDisplayContext, PoseStack, MultiBufferSource, int light, int overlay)` | 渲染入口 |
| `ItemRenderer` | `public void renderModelLists(BakedModel, ItemStack, int light, int overlay, PoseStack, VertexConsumer)`；`public BakedModel getModel(ItemStack, Level, LivingEntity, int)` | 画基础模型 |
| `BakedModelWrapper<T>` | `protected final T originalModel;` `public BakedModelWrapper(T)` | 包模型 |
| `ModelEvent.ModifyBakingResult` | `public Map<ModelResourceLocation, BakedModel> getModels()` | 替换烘好的模型 |
| `PotionFluid.BottleType` | `public static final BottleType REGULAR / SPLASH / LINGERING` | 旧存档迁移 |
| `PotionFluid.of` | `public static FluidStack of(int, PotionContents, PotionFluid.BottleType)` | 药水 → 流体 |
| `FluidStack` | `isSameFluidSameComponents(FluidStack)`（static）、`copyWithAmount(int)`、`setAmount(int)`、`getHoverName()`、`getFluidType()` | 流体能力 |
| `FluidType` | `public SoundEvent getSound(FluidStack, SoundAction)`（可为 null） | 非药水音效 |
| `LivingEntity` | `public boolean removeAllEffects()` | 牛奶语义 |
| `Minecraft` | `public Function<ResourceLocation, TextureAtlasSprite> getTextureAtlas(ResourceLocation)` | 取 sprite |
| `ModelResourceLocation` | `public static ModelResourceLocation inventory(ResourceLocation)` | 取烘好的物品模型 |

### 1.3 三个**必须知道**的坑（否则一定写错）

#### 坑 ① `IClientFluidTypeExtensions` 没有 `of(FluidStack)`

javap 全量输出只有：

```
public static IClientFluidTypeExtensions of(FluidState);
public static IClientFluidTypeExtensions of(Fluid);
public static IClientFluidTypeExtensions of(FluidType);
```

`getStillTexture(FluidStack)` / `getTintColor(FluidStack)` 存在（default，内部转调无参版本），但**取扩展实例只能传 Fluid/FluidState/FluidType**。正确写法：

```java
IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid()); // ← 传 Fluid
ResourceLocation still = ext.getStillTexture(fluid);                            // ← 这里传 FluidStack
int tint = ext.getTintColor(fluid);                                            // ← 这里传 FluidStack
```

**为什么必须传 FluidStack 给后两个**：`create:potion` 的 `PotionFluid$PotionFluidType` 重写了 `getTintColor(FluidStack)`，字节码里是
`FluidStack.getOrDefault(DataComponents.POTION_CONTENTS, …).getColor()` —— 也就是说**药水的颜色来自 FluidStack 上的 POTION_CONTENTS 组件**。若我们存药水时把组件丢了，窗口会画成默认色；`SimpleFluidContent.CODEC/STREAM_CODEC` 基于 `FluidStack.OPTIONAL_CODEC/OPTIONAL_STREAM_CODEC`，**组件是跟着走的**，所以药水颜色天然正确。

#### 坑 ② `getCustomRenderer()` 只在 `BakedModel#isCustomRenderer() == true` 时才被调用

`ItemRenderer#render`（反编译 NeoForge 版 `ItemRenderer.java` 第 125、156 行）原文：

```java
p_115151_ = net.neoforged.neoforge.client.ClientHooks.handleCameraTransforms(p_115147_, p_115151_, p_270188_, p_115146_);
p_115147_.translate(-0.5F, -0.5F, -0.5F);
if (!p_115151_.isCustomRenderer() && (!p_115144_.is(Items.TRIDENT) || flag)) {
    ... 正常画模型 ...
} else {
    IClientItemExtensions.of(p_115144_).getCustomRenderer().renderByItem(...);
}
```

普通 `item/generated` 模型（`SimpleBakedModel`）`isCustomRenderer()` 恒为 `false` → **自定义渲染器永远不会被调用**。
所以必须让注射器的 BakedModel 返回 `true`。两条路：

| 方案 | 做法 | 代价 |
|------|------|------|
| **A（本文采用）** | 用 `BakedModelWrapper` 包住 `synthesis:item/syringe` 的烘好模型并 `isCustomRenderer()→true`（`ModelEvent.ModifyBakingResult` 里替换） | 多一个 ~20 行的包装类；`syringe.json` 保持普通 `item/generated` |
| B（备选） | `syringe.json` 改 `"parent": "builtin/entity"` + 另建 `syringe_body.json` 基础模型 + `ModelEvent.RegisterAdditional` 注册 + 自己抄一份 `display` 变换 | 多一个 JSON、要复制 `display` 块、要 `ModelManager.getModel()` 查表 |

> **项目里已有的反例（重要）**：`content/gas_collector/client/GasCollectorRenderer` 是 `BlockEntityWithoutLevelRenderer`，但 `assets/synthesis/models/item/gas_collector.json` 是普通模型（**无 `parent`、无 `loader`**，实测顶层键为 `format_version/credit/texture_size/textures/elements/display/groups`）→ `isCustomRenderer()` 为 false → **该渲染器目前是死代码，瓶内气体其实从未被画出来**。本设计**不能照抄它**；要么用方案 A，要么用方案 B。

#### 坑 ③ `renderByItem` 进来时 pose 已被平移过

`ItemRenderer#render` 在调用我们之前已经：① `handleCameraTransforms` 应用了显示变换（GUI/手持/掉落/展示框…）；② `translate(-0.5, -0.5, -0.5)`。
所以**不要在 `renderByItem` 里再调用 `itemRenderer.render(...)` 或 `model.applyTransform(...)`**：`render(...)` 会再走一次 `handleCameraTransforms` + 再平移一次（双重变换），而且当模型是 customRenderer 时会**无限递归**。
本设计的做法：**不额外平移**，直接把流体四边形画在与基础模型**同一个模型坐标系**里（模型 0..1 = 16 像素，`ItemModelGenerator` 的 `MIN_Z=7.5f/MAX_Z=8.5f` 就是这套坐标）。

> Create 自己的 `CustomRenderedItemModelRenderer#renderByItem` 里有一句 `pose.translate(0.5f, 0.5f, 0.5f)`（把 ItemRenderer 的 −0.5 抵消掉），那是给它的 `PartialItemModelRenderer` 用的。**我们不需要**：不抵消时，模型 0..1 的坐标同样成立（只是整体带着 −0.5 的偏移），而"模型像素 / 16"这套数正好是 §8.5 里推导出的窗口坐标。

---

## 2. 数据模型

### 2.1 组件

| 项 | 值 |
|----|-----|
| 组件 id | `synthesis:syringe_fluid` |
| 类型 | `DataComponentType<SimpleFluidContent>` |
| 载荷 | 一个完整的 `FluidStack`（流体 + 量 + **组件补丁**），量 ∈ `[1, 250]` |
| 何时存在 | 针内有流体时；空针**没有该组件**（不设默认值，NBT 最干净） |
| 同步 | `networkSynchronized(STREAM_CODEC)` —— **必须**，否则客户端拿不到流体、窗口永远是空的 |

> 不设 `Item.Properties#component(...)` 默认值：`getOrDefault(type, SimpleFluidContent.EMPTY)` 足够，且空针的物品 NBT 与旧版"空针"逐字节一致。

### 2.2 状态机

| 状态 | 组件 | 贴图 | 能否注射 | 能否继续灌注 |
|------|------|------|----------|--------------|
| 空针 | 无 | `syringe_body` 的空窗口 | 否 | 能，任意流体 |
| 半针 | 有，量 1..249 | 窗口画该流体 | 能（一次用完） | 只能续**同种同组件**流体 |
| 满针 | 有，量 250 | 窗口画该流体 | 能 | 不能（fill 返回 0） |

> "半针"与"满针"的注射效果完全相同（效果按"这一针"算，不按 mB 算）；窗口默认画满（§8.7 给了按量裁剪的可选加强）。

---

## 3. 组件注册（新文件 `content/syringe/SyringeFluidComponents.java`）

```java
package com.zhushi.synthesis.content.syringe;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.component.DataComponentType;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 注射器的流体组件。
 *
 * <p>{@link DeferredRegister.DataComponents#registerComponentType} 是 NeoForge 21.1 提供的数据组件专用注册入口，
 * 签名（javap 核对）：{@code <D> DeferredHolder<DataComponentType<?>, DataComponentType<D>>
 * registerComponentType(String name, UnaryOperator<DataComponentType.Builder<D>> operator)}。</p>
 *
 * <p>{@link DataComponentType.Builder} 只有三个方法：{@code persistent(Codec)}、
 * {@code networkSynchronized(StreamCodec<? super RegistryFriendlyByteBuf, T>)}、{@code build()}。
 * 这里不透传 builder，直接 return builder.persistent(...).networkSynchronized(...) —— 由 registerComponentType 内部 build()。</p>
 */
public final class SyringeFluidComponents {

    private SyringeFluidComponents() {
    }

    /** 组件注册器（在 SynthesisMod 构造里 register(modEventBus)）。 */
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(SynthesisMod.MOD_ID);

    /**
     * 注射器内的流体：{@code synthesis:syringe_fluid}。
     * <p>持久化用 {@code SimpleFluidContent.CODEC}（= FluidStack.OPTIONAL_CODEC，含组件补丁，
     * 所以药水的 POTION_CONTENTS 会被原样存下来）；同步用 {@code SimpleFluidContent.STREAM_CODEC}。</p>
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> SYRINGE_FLUID =
            DATA_COMPONENTS.registerComponentType("syringe_fluid",
                    builder -> builder
                            .persistent(SimpleFluidContent.CODEC)
                            .networkSynchronized(SimpleFluidContent.STREAM_CODEC));
}
```

**挂到 mod 总线**（`SynthesisMod` 构造里，紧挨其它 `register(modEventBus)`）：

```java
SyringeFluidComponents.DATA_COMPONENTS.register(modEventBus);
```

要点：

- `registerComponentType` 的 lambda 返回 `DataComponentType.Builder<SimpleFluidContent>`，**不要**自己 `build()`（内部会 build 并注册）。
- 取组件时用 `SyringeFluidComponents.SYRINGE_FLUID.get()`（`DataComponentType<SimpleFluidContent>`），不要用不带泛型的裸类型，否则 `ItemStack#get` / `#getOrDefault` 编译不过。
- 该组件**不是** `DataComponents` 里的原版组件，`stack.get(...)` 只在这个 mod 的注册存在时才有值。

---

## 4. `SyringeItem` 改造（读写 + 迁移 + tooltip）

### 4.1 常量与读写

```java
public class SyringeItem extends Item {

    /** 容量 250 mB（= Create 一瓶药水，1 瓶 = 1 满针）。 */
    public static final int CAPACITY = 250;

    /** 旧存档（1.0.68 及以前）在 CUSTOM_DATA 里用的量键，仅用于迁移。 */
    public static final String LEGACY_AMOUNT_KEY = "PotionAmount";

    // ---------- 读 ----------

    /**
     * 读针内流体。<b>只读</b>：新组件不存在时用旧存档的 POTION_CONTENTS 现算一份返回，
     * 但<b>不写回</b>（渲染/tooltip 这类可能跑在客户端只读路径上的代码可以安全调用）。
     */
    public static FluidStack getFluid(ItemStack stack) {
        SimpleFluidContent content = stack.get(SyringeFluidComponents.SYRINGE_FLUID.get());
        if (content != null && !content.isEmpty()) {
            return content.copy();
        }
        return convertLegacy(stack);   // 旧存档，见 §10
    }

    /** 针内流体量（mB），空针为 0。 */
    public static int getAmount(ItemStack stack) {
        return getFluid(stack).getAmount();
    }

    /** 是否有流体（可注射）。 */
    public static boolean isCharged(ItemStack stack) {
        return !getFluid(stack).isEmpty();
    }

    // ---------- 写 ----------

    /** 写入流体：量 clamp 到 [1, 250]，<=0 等价于 {@link #clear(ItemStack)}；顺手清掉旧键。 */
    public static void setFluid(ItemStack stack, FluidStack fluid) {
        if (fluid == null || fluid.isEmpty() || fluid.getAmount() <= 0) {
            clear(stack);
            return;
        }
        FluidStack clamped = fluid.copy();
        clamped.setAmount(Mth.clamp(clamped.getAmount(), 0, CAPACITY));
        stack.set(SyringeFluidComponents.SYRINGE_FLUID.get(), SimpleFluidContent.copyOf(clamped));
        removeLegacyKeys(stack);
    }

    /** 变回空针：删新组件 + 删旧组件/旧键（旧存档里残留的两个键也一并清掉）。 */
    public static void clear(ItemStack stack) {
        stack.remove(SyringeFluidComponents.SYRINGE_FLUID.get());
        stack.remove(DataComponents.POTION_CONTENTS);
        removeLegacyKeys(stack);
    }
}
```

- `SimpleFluidContent` 是不可变载体：写入必须 `SimpleFluidContent.copyOf(fluid)`，**不要**想着改它里面的 stack。
- `setFluid` 里 `removeLegacyKeys` 是必须的：迁移完成后物品上不能同时留着旧组件，否则“空针”不等于新合成品。

### 4.2 `removeLegacyKeys`（从旧版 `clear` 抄过来）

```java
private static void removeLegacyKeys(ItemStack stack) {
    CustomData data = stack.get(DataComponents.CUSTOM_DATA);
    if (data == null) return;
    CompoundTag tag = data.copyTag();
    if (!tag.contains(LEGACY_AMOUNT_KEY)) return;
    tag.remove(LEGACY_AMOUNT_KEY);
    if (tag.isEmpty()) {
        stack.remove(DataComponents.CUSTOM_DATA);
    } else {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
}
```

---

## 5. 流体能力（`SyringeFluidHandler` 改成"任意流体"）

容量仍为 250，`Capabilities.FluidHandler.ITEM` 的注册点不动（`SynthesisMod#registerCapabilities` 已有）。

### 5.1 `fill` 规则表（实现必须与此一致）

| 现状 \ 来液 | 空针 | 同种同组件（未满） | 同种同组件（已满） | 异种/异组件 | 空栈 |
|---|---|---|---|---|---|
| 接受量 | `min(量, 250)` | `min(量, 250 - 当前)` | 0 | 0 | 0 |
| 组件变化 | 写入 `copyWithAmount(accepted)` | 量累加（保留原 FluidStack 的组件） | 无 | 无 | 无 |

- "同种"判定用 `FluidStack.isSameFluidSameComponents(stored, resource)`：**流体相同 + 组件补丁相同**才算同种（所以"速度药水"和"力量药水"是两种，不能混）。
- 返回 0 → 注液机不消耗流体、每 tick 重试（Create 行为，不会卡住）。
- 不做"异种自动倒掉重灌"：行为可预测优先。

### 5.2 `drain` 规则

| 方法 | 规则 |
|------|------|
| `drain(FluidStack resource, action)` | `resource` 与存量**同种同组件**才给，否则 `FluidStack.EMPTY`（标准契约：抽出的必须和要求的对得上）；然后委托 `drain(resource.getAmount(), action)` |
| `drain(int maxDrain, action)` | 抽 `min(maxDrain, 存量)`；`execute` 时若抽满则 `SyringeItem.clear(...)`（变回空针），否则 `setFluid(存量 - 抽走量)`（保留组件） |

> **"drain 全量"的含义**：注射器里是"一针"这种不可分剂量，调用方（Create 物品排水口、其它模组的流体接口）通常一次给足 `maxDrain >= 250`，此时**一次性抽干**。我们仍遵守 `IFluidHandler` 契约，不返回超过 `maxDrain` 的量——否则会污染调用方的罐子。

### 5.3 代码骨架（全文）

```java
package com.zhushi.synthesis.content.syringe;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * 注射器的物品流体能力：<b>接受任意流体</b>，容量 {@link SyringeItem#CAPACITY} = 250 mB。
 *
 * <p>直接改写传入的 {@link ItemStack}（NeoForge 物品能力的标准做法）：能力提供者每次查询都会 new 一个 handler，
 * {@code stack} 就是查询时的那一份，{@link #getContainer()} 原样返回即可
 * （Create 的注液机/物品排水口靠它把改完的 stack 写回置物台）。</p>
 */
public class SyringeFluidHandler implements IFluidHandlerItem {

    private final ItemStack container;

    public SyringeFluidHandler(ItemStack container) {
        this.container = container;
    }

    @Override
    public ItemStack getContainer() {
        return container;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public int getTankCapacity(int tank) {
        return SyringeItem.CAPACITY;
    }

    /** 任意流体都合法（空栈除外）。 */
    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return stack != null && !stack.isEmpty();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return SyringeItem.getFluid(container);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return 0;
        }
        FluidStack stored = SyringeItem.getFluid(container);
        int current = stored.getAmount();
        if (current >= SyringeItem.CAPACITY) {
            return 0;                                                     // 满针：拒绝
        }
        if (current > 0 && !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return 0;                                                     // 异种（含异组件药水）：拒绝
        }
        int accepted = Math.min(resource.getAmount(), SyringeItem.CAPACITY - current);
        if (accepted <= 0) {
            return 0;
        }
        if (action.execute()) {
            // 空针用来液（保留其组件补丁），续灌用存量（保留原组件），只改量
            FluidStack merged = current > 0 ? stored : resource.copy();
            merged.setAmount(current + accepted);
            SyringeItem.setFluid(container, merged);
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        FluidStack stored = SyringeItem.getFluid(container);
        if (stored.isEmpty() || !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        FluidStack stored = SyringeItem.getFluid(container);
        if (stored.isEmpty() || maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        int drained = Math.min(maxDrain, stored.getAmount());
        FluidStack out = stored.copyWithAmount(drained);                   // 带组件，下游才认得出是哪瓶药水
        if (action.execute()) {
            if (drained >= stored.getAmount()) {
                SyringeItem.clear(container);                              // 抽干 → 空针
            } else {
                SyringeItem.setFluid(container, stored.copyWithAmount(stored.getAmount() - drained));
            }
        }
        return out;
    }
}
```

> 能力注册保持不变（`SynthesisMod#registerCapabilities`）：
> ```java
> event.registerItem(Capabilities.FluidHandler.ITEM,
>         (stack, ctx) -> new SyringeFluidHandler(stack), SynthesisItems.SYRINGE);
> ```
> **只给注射器注册**，不要用 `ITEMS.getEntries()` 通配。

---

## 6. 注射语义（药水 / 牛奶 / 其它）

### 6.1 分派表

| 流体 | 判定 | 行为 | 音效 |
|------|------|------|------|
| `create:potion` | `fluid.getFluid().getFluidType() instanceof PotionFluid.PotionFluidType`，或 `fluid.get(DataComponents.POTION_CONTENTS) != null` | 逐条施加：`duration = max(1, ceil(d × 1.5))`、`amplifier = a + 1`，保留 `ambient/visible/showIcon` | `SoundEvents.BOTTLE_EMPTY`（0.7 / 1.3，`SoundSource.PLAYERS`） |
| `minecraft:milk` / `minecraft:flowing_milk` | 注册表 id 判定（见下） | `player.removeAllEffects()`（与原版牛奶桶一致） | 该流体的 `SoundActions.BUCKET_EMPTY`，退回 `SoundEvents.BUCKET_EMPTY` |
| 其它任意流体 | 兜底 | **只消耗，不施加任何效果** | 该流体的 `SoundActions.BUCKET_EMPTY`，退回 `SoundEvents.BUCKET_EMPTY` |

注射后**一律** `SyringeItem.clear(stack)`（创造模式也一样），并 `player.getCooldowns().addCooldown(item, 20)`。

### 6.2 为什么牛奶必须按 id 判，不能引用 `NeoForgeMod.MILK`

`NeoForgeMod.java` 源码（merged jar 内）原文：

```java
private static boolean enableMilkFluid = false;
...
public void registerFluids(RegisterEvent event) {
    if (enableMilkFluid) {                       // ← 默认 false！
        ... helper.register(MILK.getId(), new BaseFlowingFluid.Source(properties)); ...
    }
}
```

`minecraft:milk` 只有别的 mod 主动调 `NeoForgeMod.enableMilkFluid()` 时才会注册。因此 `NeoForgeMod.MILK.get()` 在多数整合包里是 **null**，`fluid.is(NeoForgeMod.MILK.get())` 会 NPE。用注册表 id 判：

```java
private static boolean isMilk(FluidStack fluid) {
    if (fluid.isEmpty()) return false;
    ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid.getFluid());
    return id.getNamespace().equals("minecraft")
            && (id.getPath().equals("milk") || id.getPath().equals("flowing_milk"));
}
```

### 6.3 注射实现（全文）

```java
/** 服务端注射：按流体类型分派，最后清空 + 冷却。 */
private static void inject(Level level, Player player, ItemStack syringe, FluidStack fluid) {
    if (isPotionFluid(fluid)) {
        PotionContents contents = fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        for (MobEffectInstance base : contents.getAllEffects()) {
            int duration = Math.max(1, (int) Math.ceil(base.getDuration() * 1.5D));
            int amplifier = base.getAmplifier() + 1;
            player.addEffect(new MobEffectInstance(base.getEffect(), duration, amplifier,
                    base.isAmbient(), base.isVisible(), base.showIcon()));
        }
        level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_EMPTY,
                SoundSource.PLAYERS, 0.7F, 1.3F);
    } else if (isMilk(fluid)) {
        player.removeAllEffects();
        playFluidSound(level, player, fluid, 0.8F, 1.0F);
    } else {
        // 其它流体：只消耗，不施加效果
        playFluidSound(level, player, fluid, 0.8F, 1.0F);
    }

    SyringeItem.clear(syringe);                                  // 一律清空（创造模式同样）
    player.getCooldowns().addCooldown(syringe.getItem(), 20);    // 1 秒冷却
}

private static void playFluidSound(Level level, Player player, FluidStack fluid, float volume, float pitch) {
    SoundEvent sound = fluid.getFluidType().getSound(fluid, SoundActions.BUCKET_EMPTY);   // 可能为 null
    level.playSound(null, player.blockPosition(),
            sound != null ? sound : SoundEvents.BUCKET_EMPTY,
            SoundSource.PLAYERS, volume, pitch);
}

private static boolean isPotionFluid(FluidStack fluid) {
    return !fluid.isEmpty()
            && (fluid.getFluid().getFluidType() instanceof PotionFluid.PotionFluidType
                || fluid.get(DataComponents.POTION_CONTENTS) != null);
}
```

`use()` 相应改为：

```java
@Override
public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
    ItemStack stack = player.getItemInHand(hand);
    if (!level.isClientSide) {
        SyringeItem.migrateLegacy(stack);          // §10：进游戏第一次交互时把旧存档改成新组件
    }
    FluidStack fluid = SyringeItem.getFluid(stack);

    if (!fluid.isEmpty()) {                        // 有流体 → 注射
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        inject(level, player, stack, fluid);
        return InteractionResultHolder.success(stack);
    }

    // 空针 + 另一只手的药水瓶 → 抽药（行为与旧版一致，只是改走新组件）
    InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    ItemStack off = player.getItemInHand(other);
    if (SyringeBottleFilling.isPotionBottle(off)) {
        PotionContents contents = off.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (contents.hasEffects()) {
            if (!level.isClientSide) {
                SyringeItem.setFluid(stack, PotionFluid.of(CAPACITY, contents, PotionFluid.BottleType.REGULAR));
                SyringeBottleFilling.consumeBottle(player, off, other);
                player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
            }
            return InteractionResultHolder.success(stack);
        }
    }
    return InteractionResultHolder.pass(stack);
}
```

> 旧的 `SyringeBottleFilling`（主手药水瓶 + 副手注射器的事件拦截）**不用改逻辑**，只把里面的 `setPotion(...)` 换成
> `SyringeItem.setFluid(syringe, PotionFluid.of(CAPACITY, contents, BottleType.REGULAR))`。
> 旧的 `samePotion(...)` 静态方法可以删掉（同种判定改由 `FluidStack.isSameFluidSameComponents` 负责）。

---

## 7. Tooltip

### 7.1 文案规格

```
注射器
  空针 0/250 mB                       ← 空针（灰）
  水 250/250 mB                       ← 有流体：流体 display name + 量（灰）
  速度 (03:00)                        ← 仅当 create:potion：原版效果列表（PotionContents#addPotionTooltip）
  注射：时长 ×1.5、等级 +1             ← 仅当 create:potion：暗紫
```

不再出现写死的"药水"二字（旧键 `item.synthesis.syringe.amount` 的内容是 `"药水 %1$s/%2$s mB"`，**弃用**）。

### 7.2 实现

```java
@Override
public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
    FluidStack fluid = SyringeItem.getFluid(stack);

    if (fluid.isEmpty()) {
        tooltip.add(Component.translatable("item.synthesis.syringe.empty", 0, CAPACITY)
                .withStyle(ChatFormatting.GRAY));
    } else {
        // 流体自己的显示名：FluidStack#getHoverName() → FluidType#getDescription(fluidStack)
        // 药水流体由 Create 的 PotionFluidType#getDescriptionId(FluidStack) 返回具体药水名（已在字节码里核对）
        tooltip.add(Component.translatable("item.synthesis.syringe.fluid",
                        fluid.getHoverName(), fluid.getAmount(), CAPACITY)
                .withStyle(ChatFormatting.GRAY));

        if (isPotionFluid(fluid)) {
            fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                    .addPotionTooltip(tooltip::add, 1.0F, 20.0F);
            tooltip.add(Component.translatable("item.synthesis.syringe.boost")
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
    }
}
```

### 7.3 语言键（`lang/zh_cn.json` / `en_us.json`，由 m4 负责写入）

| 键 | zh_cn | en_us |
|----|-------|-------|
| `item.synthesis.syringe` | 注射器 | Syringe |
| `item.synthesis.syringe.empty` | 空针 %1$s/%2$s mB | Empty %1$s/%2$s mB |
| `item.synthesis.syringe.fluid` | **%1$s %2$s/%3$s mB** | **%1$s %2$s/%3$s mB** |
| `item.synthesis.syringe.boost` | 注射：时长 ×1.5，等级 +1 | Injection: duration ×1.5, amplifier +1 |
| ~~`item.synthesis.syringe.amount`~~ | 删除（旧"药水"文案） | delete |

---

## 8. 客户端渲染

### 8.1 组成

| 类（`com.zhushi.synthesis.client`） | 作用 |
|--------------------------------------|------|
| `SyringeItemModel extends BakedModelWrapper<BakedModel>` | 把基础模型包一层，`isCustomRenderer() → true`，并保住这个标志不被 `applyTransform` 抹掉 |
| `SyringeItemExtensions implements IClientItemExtensions` | `getCustomRenderer()` 返回下面的渲染器（懒加载单例） |
| `SyringeRenderer extends BlockEntityWithoutLevelRenderer` | `renderByItem`：先画流体（前后两片），再画基础模型 |

### 8.2 模型包装器（关键，缺了它渲染器永不执行）

```java
package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/**
 * 让普通 item/generated 模型走上"自定义渲染器"分支。
 *
 * <p>为什么必须：{@code ItemRenderer#render} 只有在 {@code model.isCustomRenderer()} 为 true 时
 * 才调用 {@code IClientItemExtensions#getCustomRenderer()}。{@code SimpleBakedModel} 恒为 false。</p>
 *
 * <p>为什么必须重写 {@link #applyTransform}：{@code ClientHooks.handleCameraTransforms} 会调用
 * {@code model.applyTransform(ctx, pose, leftHand)} 并用返回值继续渲染。{@code BakedModelWrapper} 的默认实现
 * 把调用转给被包模型、返回的是<b>解开包装</b>的模型 → isCustomRenderer 又变回 false → 渲染器还是不会被调用。
 * Create 的 {@code CustomRenderedItemModel} 也是这么处理的（已用 javap -c 核对：
 * 先 {@code super.applyTransform(...)} 把变换写进 pose，再 {@code return this}）。</p>
 */
public class SyringeItemModel extends BakedModelWrapper<BakedModel> {

    public SyringeItemModel(BakedModel original) {
        super(original);
    }

    @Override
    public boolean isCustomRenderer() {
        return true;
    }

    @Override
    public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack pose, boolean leftHand) {
        super.applyTransform(ctx, pose, leftHand);   // 把显示变换应用进 pose（不要用返回值）
        return this;                                 // 仍然返回包装后的自己
    }

    /** 渲染器要靠它拿到真正有 quad 的模型。 */
    public BakedModel getOriginalModel() {
        return this.originalModel;
    }
}
```

### 8.3 两处注册（都在 `SynthesisClientEvents`，MOD 总线 / 仅客户端）

```java
/** ① 烘模型完成后，把注射器的 inventory 模型换成包装器。 */
@SubscribeEvent
public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
    ModelResourceLocation rl = ModelResourceLocation.inventory(
            ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "syringe"));
    BakedModel original = event.getModels().get(rl);
    if (original != null && !(original instanceof SyringeItemModel)) {
        event.getModels().put(rl, new SyringeItemModel(original));
    }
}

/** ② 注册 IClientItemExtensions（和集气瓶同一个事件）。 */
@SubscribeEvent
public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
    // ...原来的流体类型注册...
    event.registerItem(new SyringeItemExtensions(), SynthesisItems.SYRINGE.get());
}
```

要点：

- `ModelResourceLocation.inventory(ResourceLocation)` 的 key 是**物品 id**（`synthesis:syringe`）。`ModelBakery` 内部就是 `ModelResourceLocation.inventory(itemId)` 注册的（源码 `loadItemModelAndDependencies` 第 176 行），所以键必须一致。
- `ModelEvent.ModifyBakingResult` 在 `ClientHooks.onModifyBakingResult` 里 post，此时 `models` 可变，改完立刻被 `ModelManager`/`ItemModelShaper` 读走（`ItemModelShaper#rebuildCache` 之后才用）。
- 每次资源重载都会重新烘 → 每次都要包一次；用 `instanceof` 防重复包装。

### 8.4 `renderByItem` 完整方案（可直接照着写）

```java
package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.zhushi.synthesis.content.syringe.SyringeItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Matrix4f;

public final class SyringeRenderer extends BlockEntityWithoutLevelRenderer {

    // ===== 窗口几何（模型像素 → 模型坐标；推导见 §8.5）=====
    private static final float WIN_X0 = 7f / 16f;    // 0.4375
    private static final float WIN_X1 = 9f / 16f;    // 0.5625
    /** 贴图第 12 行（下沿）→ 1 - 12/16 */
    private static final float WIN_Y0 = 4f / 16f;    // 0.25
    /** 贴图第 5 行（上沿）→ 1 - 5/16 */
    private static final float WIN_Y1 = 11f / 16f;   // 0.6875

    /** item/generated 的模型平面：ItemModelGenerator 的 MIN_Z = 7.5f、MAX_Z = 8.5f（/16 后即下面两个值） */
    private static final float Z_FRONT = 8.5f / 16f + 0.001f;   // 0.53225（+Z 面外侧）
    private static final float Z_BACK  = 7.5f / 16f - 0.001f;   // 0.46775（−Z 面外侧）

    /**
     * 瓶身与流体共用的 RenderType：不排序（sortOnUpload=false）、不写深度（COLOR_WRITE）、不剔除（NO_CULL）。
     * 同一 buffer 内严格按提交顺序画：先流体、后瓶身 → 瓶身的不透明像素覆盖流体，
     * 瓶身贴图的透明窗口处露出流体。写深度会让"后画的瓶身"被先画的流体挡掉，必须关掉。
     */
    private static final RenderType SYRINGE_TYPE = RenderType.create(
            "synthesis_syringe",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, 256, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_TRANSLUCENT_SHADER)
                    .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private SyringeRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer itemRenderer = mc.getItemRenderer();

        // ① 取出真正的基础模型（我们自己包了一层，这里解开）
        BakedModel model = itemRenderer.getModel(stack, mc.level, mc.player, 0);
        if (model instanceof SyringeItemModel wrapped) {
            model = wrapped.getOriginalModel();
        }

        // ② 同一 buffer，先流体、后模型
        VertexConsumer consumer = buffer.getBuffer(SYRINGE_TYPE);
        pose.pushPose();

        FluidStack fluid = SyringeItem.getFluid(stack);     // 只读：不会写组件
        if (!fluid.isEmpty()) {
            drawFluid(fluid, pose, consumer, light);
        }

        // ③ 基础模型：不要 render(...)，它会把 camera transform 再做一遍（并对 customRenderer 递归）
        itemRenderer.renderModelLists(model, stack, light, overlay, pose, consumer);

        pose.popPose();
    }

    /** 在窗口矩形里画流体：先背面再正面（画家顺序），UV 取该流体 still 贴图的对应子矩形。 */
    private static void drawFluid(FluidStack fluid, PoseStack pose, VertexConsumer consumer, int light) {
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());  // 只有 of(Fluid)！
        ResourceLocation still = ext.getStillTexture(fluid);                              // 这里才传 FluidStack
        if (still == null) {
            return;                                     // 没定义 still 贴图的流体（Fluids.EMPTY 之外理论上不该发生）
        }
        TextureAtlasSprite sprite = Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS)      // 返回 Function<ResourceLocation, TextureAtlasSprite>
                .apply(still);
        if (sprite == null) {
            return;
        }

        // ---- tint：ARGB，高 8 位 alpha，其次 R/G/B ----
        int tint = ext.getTintColor(fluid);
        float r = ((tint >> 16) & 0xFF) / 255f;
        float g = ((tint >> 8) & 0xFF) / 255f;
        float b = (tint & 0xFF) / 255f;
        int a8 = (tint >>> 24) & 0xFF;
        float a = (a8 == 0) ? 1f : (a8 / 255f);   // 少数流体把 alpha 写成 0，按不透明处理

        // ---- UV：取 sprite 内与窗口完全对应的子矩形 ----
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float uL = u0 + (u1 - u0) * (7f / 16f);
        float uR = u0 + (u1 - u0) * (9f / 16f);
        float vT = v0 + (v1 - v0) * (5f / 16f);   // 贴图第 5 行（上沿）
        float vB = v0 + (v1 - v0) * (12f / 16f);  // 贴图第 12 行（下沿）

        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;
        Matrix4f mat = pose.last().pose();

        // 背面（−Z 侧）：先画，被正面盖住；x 方向 UV 镜像
        quad(consumer, mat,
                WIN_X1, WIN_Y0, Z_BACK, uR, vB,
                WIN_X0, WIN_Y0, Z_BACK, uL, vB,
                WIN_X0, WIN_Y1, Z_BACK, uL, vT,
                WIN_X1, WIN_Y1, Z_BACK, uR, vT,
                r, g, b, a, lu, lv);

        // 正面（+Z 侧）：后画 → 正面视角看到它
        quad(consumer, mat,
                WIN_X0, WIN_Y0, Z_FRONT, uL, vB,
                WIN_X1, WIN_Y0, Z_FRONT, uR, vB,
                WIN_X1, WIN_Y1, Z_FRONT, uR, vT,
                WIN_X0, WIN_Y1, Z_FRONT, uL, vT,
                r, g, b, a, lu, lv);
    }

    /** 一个四边形（BLOCK 顶点格式：pos / color / uv0 / uv2(lightmap) / normal）。 */
    private static void quad(VertexConsumer c, Matrix4f mat,
                             float x0, float y0, float z0, float u0, float v0,
                             float x1, float y1, float z1, float u1, float v1,
                             float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3,
                             float r, float g, float b, float a, int lu, int lv) {
        c.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setUv2(lu, lv).setNormal(0f, 0f, 1f);
    }
}
```

#### 8.4.1 提交顺序：为什么"先流体、后瓶身"（与"先模型后四边形"的差异说明）

需求原文的顺序是"先用 ItemRenderer 渲染基础模型，再画流体四边形"。**本文把两者顺序反过来**，原因是：

- `SYRINGE_TYPE` 为了不让"后画的瓶身"被"先画的流体"挡住，**关掉了深度写入**（`COLOR_WRITE`）。没有深度写入时，同一 buffer 内只能靠**提交顺序**决定覆盖关系（`sortOnUpload=false` 也保证不重排）。
- 流体先提交 → 瓶身后提交 → 瓶身的不透明像素稳定覆盖流体，**只有贴图上的透明窗口才露出流体**。这样即使美术的窗口开得不干净（见 §8.5 实测的 (8,7) 像素），也不会出现"流体糊到筒壁上"。
- 反过来（模型先、流体后）在同一套 RenderType 下也能跑，但流体四边形会覆盖窗口矩形内**所有**像素（包括不该透明的地方），视觉上更"贴纸"。若确实要按需求原文的顺序，必须改成：先 `renderModelLists(...)`，再画流体，并把 `Z_FRONT` 改成 `0.53125f`、`Z_BACK` 改成 `0.46875f`（同平面，靠提交顺序覆盖）——**代价**是失去"瓶身遮住流体"的保护。

两条路都能出图；本设计与 §13 自测清单按"先流体后瓶身"写。

`SyringeItemExtensions`（注册入口）：

```java
package com.zhushi.synthesis.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

public class SyringeItemExtensions implements IClientItemExtensions {

    private SyringeRenderer renderer;   // 懒加载：避免在 Minecraft 实例/模型集就绪前构造 BEWLR

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) {
            renderer = new SyringeRenderer();
        }
        return renderer;
    }
}
```

### 8.5 坐标推导（把"模型像素"变成"模型坐标"）

`item/generated` 的几何由 `ItemModelGenerator` 生成，源码常量 `MIN_Z = 7.5F`、`MAX_Z = 8.5F`（单位 1/16 方块），
平面四边形的 x/y 是 0..16。UV 是 `SOUTH` 面 `[0,0,16,16]`，所以**贴图第 0 行（最上）对应 y=16**：

```
模型坐标 y = 1 − (贴图行号 / 16)
模型坐标 x = 贴图列号 / 16
```

据此：

| 项 | 贴图像素 | 模型坐标 |
|----|----------|----------|
| 窗口左 | x = 7 | `7/16 = 0.4375` |
| 窗口右 | x = 9（半开区间 [7,9)） | `9/16 = 0.5625` |
| 窗口下沿 | 第 12 行 | `1 − 12/16 = 4/16 = 0.25` |
| 窗口上沿 | 第 5 行 | `1 − 5/16 = 11/16 = 0.6875` |
| 瓶身平面（后） | z = 7.5 | `7.5/16 = 0.46875` |
| 瓶身平面（前） | z = 8.5 | `8.5/16 = 0.53125` |

> 窗口宽 2 px、高 7 px，正好是 `syringe_body.png` 上的开窗。**实测**该贴图 16×16 的 alpha 图（`System.Drawing` 逐像素导出）：
> 透明格为 `x∈[7,8]`、`y∈[5,11]`，与上面的常量完全吻合；**唯一例外是 (x=8, y=7) 这一格是不透明像素**
> —— 美术若不改，窗口第 3 行会露 1 px 筒壁。m3 落地时要么让美术补这一格透明，要么把该像素当"玻璃反光"接受。

> UV 的取法与几何一致：sprite 的 `getU0()/getU1()` 是这张 still 贴图在 atlas 里的左/右，`getV0()/getV1()` 是上/下。
> 我们要的是"贴图里第 7..9 列、第 5..12 行"这一块 → 按比例插值，于是 `uL/uR/vT/vB` 与几何使用同一组比例，图案与方块里的流体纹理 1:1 对齐（不会拉伸变形）。

### 8.6 光照 / overlay / display context

| 项 | 做法 | 依据 |
|----|------|------|
| `packedLight` | 原样用：`lu = light & 0xFFFF`、`lv = (light >>> 16) & 0xFFFF`，写进 `setUv2(lu, lv)` | `VertexConsumer#setLight(int)` 就是 `setUv2(packedLight & 65535, packedLight >> 16 & 65535)`（sources jar 核对）；GUI 下 light = `0xF000F0`（满亮），与普通物品一致 |
| `overlay` | **不伪造**：`DefaultVertexFormat.BLOCK` 没有独立 overlay 通道，overlay 只透传给 `renderModelLists(...)`（基础模型走原版路径，含受伤闪红处理） | BLOCK 格式为 pos/color/uv0/uv2/normal 五元素 |
| `ItemDisplayContext` | **完全透传**：不 `switch (ctx)`、不写死 GUI/手持；显示变换已由 `ItemRenderer#render` 在调用前应用，我们只画在同一个 pose 上。第三/第一人称、`GROUND`、`FIXED`、`HEAD`、展示框、掉落物都自动正确 | `ItemRenderer#render` 第 123 行 `handleCameraTransforms` 在 `renderByItem` **之前** |
| 为什么画**前、后两个**四边形 | 手里/地上会从背面看到物品（尤其第一人称换手、掉落旋转）；`NO_CULL` 下每片双面可见，但仍画两片是为了让 UV 与 x 方向镜像对称、避免镜面文字感 | — |

### 8.7 流体量 → 窗口填充（可选加强，不属本次验收）

默认**整窗填满**（只要 `amount > 0`）。若要按量显示液面（如 100/250 只填 40%），把正面/背面四边形的 `WIN_Y0` 换成：

```java
float ratio = Math.min(1f, fluid.getAmount() / (float) SyringeItem.CAPACITY);
float yBottom = WIN_Y0;                       // 下沿固定
float yTop = WIN_Y0 + (WIN_Y1 - WIN_Y0) * ratio;
// vB 也要跟着插值：vBottom = vB - (vB - vT) * ratio   （vB 是下沿，vT 是上沿）
```

不做也不影响本次需求。

---

## 9. 资源 / 模型改动

### 9.1 `assets/synthesis/models/item/syringe.json`（改）

```json
{
  "parent": "minecraft:item/generated",
  "textures": {
    "layer0": "synthesis:item/syringe_body"
  }
}
```

- 去掉整个 `overrides` 数组（`synthesis:filled` 谓词不再存在，留着会让模型找不到 `syringe_filled`）。
- `layer0` 从 `synthesis:item/syringe` 改成 `synthesis:item/syringe_body`（开窗版）。
- 不需要 `builtin/entity`：本设计用 §8.2 的包装器让 `isCustomRenderer()` 为 true。

### 9.2 待删文件

| 路径 | 原因 |
|------|------|
| `assets/synthesis/models/item/syringe_filled.json` | 满针模型不再存在（外观由渲染器实时画） |
| `assets/synthesis/textures/item/syringe_liquid.png` | 染色蒙版不再需要（改用流体自己的 still 贴图） |
| `assets/synthesis/textures/item/syringe.png` | **可选**：已无引用（grep 只有旧 `syringe.json` 引用它）。删除前再 grep 一次确认 |

### 9.3 `SynthesisClientEvents` 要删掉的代码

| 位置 | 删什么 |
|------|--------|
| `onClientSetup(...)` 末尾 | `event.enqueueWork(() -> ItemProperties.register(SynthesisItems.SYRINGE.get(), ... "filled" ...))` 整段 |
| `onRegisterItemColors(...)` | **整个方法**（连同 `@SubscribeEvent`）——不再用 `RegisterColorHandlersEvent.Item` 给注射器染色 |
| import | `net.minecraft.client.renderer.item.ItemProperties`、`net.minecraft.core.component.DataComponents`、`net.minecraft.world.item.alchemy.PotionContents`、`net.neoforged.neoforge.client.event.RegisterColorHandlersEvent`、`net.minecraft.client.color.item.ItemColors`；`ResourceLocation`/`SyringeItem` 若别处仍用则保留 |

要**加**的：§8.3 的两个事件方法 + `import net.neoforged.neoforge.client.event.ModelEvent;`、`import net.minecraft.client.resources.model.BakedModel;`、`import net.minecraft.client.resources.model.ModelResourceLocation;`。

---

## 10. 旧存档兼容（`POTION_CONTENTS` → `create:potion`）

### 10.1 原则

- **惰性迁移，永不崩**：不写 DataFixer、不写 `DataComponentPatch` 迁移表；旧物品在**读取**时按需转换。
- **读路径只读**：`getFluid(stack)` 可以跑在客户端渲染里，绝不能顺手 `stack.set(...)`（会改客户端影子栈）。
- **写回只发生在服务端明确时机**：`inventoryTick`（服务端）、`use()`（服务端）、流体能力 `fill/drain` 的 `EXECUTE` 分支。

### 10.2 转换实现

```java
/** 旧存档的"量"：CUSTOM_DATA 的 PotionAmount；没有就按满针算。 */
private static int legacyAmount(ItemStack stack) {
    CustomData data = stack.get(DataComponents.CUSTOM_DATA);
    if (data == null) {
        return CAPACITY;
    }
    return Math.max(1, data.copyTag().getInt(LEGACY_AMOUNT_KEY));
}

/** 纯转换，不写回：旧 POTION_CONTENTS → 250mB 的 create:potion 流体。 */
private static FluidStack convertLegacy(ItemStack stack) {
    PotionContents legacy = stack.get(DataComponents.POTION_CONTENTS);
    if (legacy == null || !legacy.hasEffects()) {
        return FluidStack.EMPTY;                 // 旧版"无效药水"的空针
    }
    return PotionFluid.of(Mth.clamp(legacyAmount(stack), 1, CAPACITY),
            legacy, PotionFluid.BottleType.REGULAR);
}

/**
 * 惰性迁移：把旧组件换成新组件并删掉旧键。
 * @return 是否发生了迁移（调用方可用来判断要不要 setChanged/markDirty）
 */
public static boolean migrateLegacy(ItemStack stack) {
    if (stack.get(SyringeFluidComponents.SYRINGE_FLUID.get()) != null) {
        return false;                            // 已经是新格式
    }
    if (stack.get(DataComponents.POTION_CONTENTS) == null) {
        return false;                            // 本来就空
    }
    FluidStack converted = convertLegacy(stack); // 用旧数据算
    if (!converted.isEmpty()) {
        stack.set(SyringeFluidComponents.SYRINGE_FLUID.get(), SimpleFluidContent.copyOf(converted));
    }
    stack.remove(DataComponents.POTION_CONTENTS);
    removeLegacyKeys(stack);
    return true;
}

/** 服务端 tick：进游戏第一次拿到针就迁移（不用等到右键）。 */
@Override
public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
    if (!level.isClientSide) {
        migrateLegacy(stack);
    }
}
```

配套改动：

- `SyringeFluidHandler#fill` / `#drain` 的 `action.execute()` 分支里先 `SyringeItem.migrateLegacy(container)`（防止旧针第一次被注液机碰到时读到旧组件）。
- `SyringeBottleFilling` 的事件里、以及 `use()` 开头（服务端）各调一次 `migrateLegacy`。

### 10.3 边界

| 旧存档情形 | 迁移结果 |
|------------|----------|
| 空针（无 `POTION_CONTENTS`） | 不迁移，仍是空针；旧 `CUSTOM_DATA{}` 不会被清（无影响） |
| 有 `POTION_CONTENTS` + `PotionAmount=250` | → `create:potion` 250 mB，`BottleType.REGULAR`，药水名/颜色/效果全保留（组件补丁一起进新组件） |
| 有 `POTION_CONTENTS` + `PotionAmount=100` | → 100 mB 药水（半针；注射效果与满针相同，与旧行为一致） |
| `POTION_CONTENTS` 存在但无效果（水瓶子误操作） | `convertLegacy` 返回 EMPTY → 只删旧组件，物品变空针（旧版也是这样清空） |
| 药水瓶型是喷溅/滞留（旧版只存效果，不存瓶型） | 一律按 `REGULAR` 处理（与旧版行为一致，不会突然变喷溅） |
| 迁移后 | 物品上只有 `synthesis:syringe_fluid`；`POTION_CONTENTS`、`PotionAmount` 都已删除 → 与新版空针/满针逐字节同构 |

---

## 11. 文件清单（路径 → 作用）

> 路径相对 `synthesis/`。"新增/修改/删除"以本次需求为准。

| 文件 | 类型 | 作用 |
|------|------|------|
| `docs/syringe-fluid.md` | 新增（本文） | 设计规格 |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeFluidComponents.java` | 新增 | `DeferredRegister.DataComponents` + `synthesis:syringe_fluid` 组件 |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeItem.java` | 修改 | 组件读写（`getFluid/setFluid/clear/migrateLegacy`）、注射分派（药水/牛奶/其它）、tooltip |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeFluidHandler.java` | 修改 | 任意流体 fill/drain（容量 250） |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeBottleFilling.java` | 修改 | 药水瓶 → 针，改调 `setFluid(PotionFluid.of(...))` |
| `src/main/java/com/zhushi/synthesis/SynthesisMod.java` | 修改 | `SyringeFluidComponents.DATA_COMPONENTS.register(modEventBus)` |
| `src/main/java/com/zhushi/synthesis/client/SyringeItemModel.java` | 新增（客户端） | `BakedModelWrapper`，`isCustomRenderer()→true`，`applyTransform` 返回自身 |
| `src/main/java/com/zhushi/synthesis/client/SyringeRenderer.java` | 新增（客户端） | `BlockEntityWithoutLevelRenderer`：流体两面 + 基础模型 |
| `src/main/java/com/zhushi/synthesis/client/SyringeItemExtensions.java` | 新增（客户端） | `IClientItemExtensions#getCustomRenderer` |
| `src/main/java/com/zhushi/synthesis/SynthesisClientEvents.java` | 修改 | 删 `synthesis:filled` 谓词 + 删 `RegisterColorHandlersEvent.Item` 染色；加 `ModelEvent.ModifyBakingResult` + `RegisterClientExtensionsEvent` 注册 |
| `src/main/resources/assets/synthesis/models/item/syringe.json` | 修改 | `layer0 → synthesis:item/syringe_body`，删 `overrides` |
| `src/main/resources/assets/synthesis/models/item/syringe_filled.json` | **删除** | 满针模型不再存在 |
| `src/main/resources/assets/synthesis/textures/item/syringe_liquid.png` | **删除** | 染色蒙版不再需要 |
| `src/main/resources/assets/synthesis/textures/item/syringe.png` | 可选删除 | 已无引用 |
| `src/main/resources/assets/synthesis/lang/zh_cn.json` / `en_us.json` | 修改（m4） | 新增 `item.synthesis.syringe.fluid`，删 `...amount` |
| `README.md` / `gradle.properties` | 修改（m4） | 版本 1.0.69、功能说明 |

---

## 12. 实现顺序

| 步 | 做什么 | 检查点 |
|----|--------|--------|
| 1 | `SyringeFluidComponents` + `SynthesisMod` 注册 | `gradlew compileJava` 通过；进游戏 `/give` 后针能正常读写（组件未用时无副作用） |
| 2 | `SyringeItem` 读写 + `migrateLegacy` + tooltip | 旧存档的针 tooltip 显示"药水名 x/250 mB"，NBT 里出现新组件、旧组件消失 |
| 3 | `SyringeFluidHandler` 改成任意流体 | 注液机灌水/原油成功；灌药水仍是 250；异种拒收 |
| 4 | 注射语义（药水/牛奶/其它） | 药水效果与 1.0.68 完全一致；牛奶清效果；水/油只消耗 |
| 5 | `syringe.json` 改贴图 + 删两个资源文件 + 清 `SynthesisClientEvents` | 编译通过；游戏里针的外观暂时"没有液体"（渲染器还没上） |
| 6 | `SyringeItemModel` + `ModelEvent.ModifyBakingResult` + `SyringeItemExtensions` | 进游戏不崩；日志无 "Unable to bake model" |
| 7 | `SyringeRenderer` 画流体 | 窗口出现该流体的 still 贴图 + 颜色；GUI/手持/掉落都对 |
| 8 | lang + README + 版本号（m4 节点） | `gradlew build` 出 jar |

---

## 13. 游戏内自测清单

| # | 步骤 | 期望 |
|---|------|------|
| 1 | `/give @s synthesis:syringe` | tooltip：`空针 0/250 mB` |
| 2 | 注液机（储罐装水）灌置物台上的空针 | 灌满 250；tooltip `水 250/250 mB`；窗口显示**水**的 still 贴图 + 水蓝 |
| 3 | 换原油 / 岩浆 / 本模组的氨 | 各自贴图与颜色都正确（不串色、不显示紫黑格） |
| 4 | 用装 100 mB 的注液机 | 半针（tooltip 100/250），可注射 |
| 5 | 药水（`create:potion`）灌注 | tooltip 显示**药水名**（如"迅捷药水"）+ 量 + 效果列表；窗口颜色 = 该药水颜色 |
| 6 | 对着空气右键满针药水 | 时长 ×1.5、等级 +1（与 1.0.68 一致）；针变空；`BOTTLE_EMPTY` 音 |
| 7 | 牛奶流体注射（整合包需有 `enableMilkFluid`） | 全部效果被清除；针变空；有音效 |
| 8 | 水 / 原油注射 | **不产生任何效果**；针变空；有该流体的倒液音效 |
| 9 | 已满的针再灌 | 灌不进，储罐不减少 |
| 10 | 针里是水，再灌原油 | 灌不进（不混装），储罐不减少 |
| 11 | 物品排水口抽针里的水 | 抽干 → 变空针 |
| 12 | 创造模式注射 | 照样清空，注射器不消失 |
| 13 | 注射后 1 秒内再右键 | 无响应（20 tick 冷却） |
| 14 | GUI / 手持（第一人称）/ 第三人称 / 掉落物 / 展示框 | 窗口位置**处处正确**，不偏移、不缩放错、不只在 GUI 对 |
| 15 | **旧存档**：升级前存了半针药水的针 | 进游戏 tooltip 正常、能注射；用 `/data get entity @s Inventory` 确认已是 `synthesis:syringe_fluid`，旧 `PotionContents` 已消失 |
| 16 | 旧存档的针直接放注液机 | 不崩；能继续灌（迁移发生在 fill 的 execute 分支） |
| 17 | 专用服务器 + 客户端 | 窗口流体可见（组件同步生效）；服务端日志无异常 |
| 18 | 资源重载（F3+T） | 窗口仍在（包装器每次重载都重新包） |

---

## 14. 风险与已知取舍

| 风险 | 说明 / 缓解 |
|------|-------------|
| **忘了包模型 → 渲染器静默不执行** | 这是本项目已经踩过的坑（`GasCollectorRenderer` 目前就是死代码）。落地后先在 `renderByItem` 里打一条 debug 日志确认被调用，再删日志 |
| `applyTransform` 返回被包模型 → 标志丢失 | 必须 `return this`（§8.2 注释已写明原因，Create 同款做法） |
| 自定义 RenderType 关掉了深度写入 | 靠"先流体后瓶身"的提交顺序；若某些角度出现遮挡异常，回退方案：改用 `Sheets.translucentItemSheet()` + 让流体 z 更靠外（`Z_FRONT + 0.01`）+ 让深度测试决定（会失去"瓶身覆盖流体"的保证，需要美术把窗口做成真正的洞） |
| 药水颜色丢失 | 组件用 `SimpleFluidContent`（含组件补丁）就能保住 `POTION_CONTENTS`；**不要**用 `new FluidStack(fluid, n)` 重建（会丢组件） |
| 牛奶流体默认不存在 | 用注册表 id 判定（§6.2），**禁止**直接 `NeoForgeMod.MILK.get()` |
| `drain` 语义 | 我们返回 `min(maxDrain, 存量)`；"全量抽干"只在调用方给足 `maxDrain` 时发生（契约要求如此，否则污染调用方储罐） |
| 渲染器里读组件 | `getFluid` 是只读的（迁移只在服务端写回），客户端渲染不会改影子栈 |
| `syringe_body.png` 的 (8,7) 是不透明像素 | 美术修 1 格，否则窗口第 3 行露筒壁（§8.5 实测数据） |
| 半针外观 | 默认整窗填满（与旧版"有量就显示满"一致）；按量裁剪是可选项（§8.7） |
| 组件同步遗漏 | `networkSynchronized` 漏了会表现为"单人正常、服务器窗口全空"，自测第 17 条专门验这个 |
| 旧 `item.synthesis.syringe.amount` 文案 | 若不删，会出现"药水 水 250/250 mB"这种重复；m4 负责清理 |

---

## 15. 附：怎么自己复核这些 API

核对用的 javap 命令全部在 §1.1（直接复制即可跑）。下面这些结论都能在 sources jar 里看到原文：

| 结论 | 出处（sources jar 内路径 / 源码位置） |
|------|--------------------------------------|
| `SimpleFluidContent` 字段与方法 | `net/neoforged/neoforge/fluids/SimpleFluidContent.java`（全文 126 行） |
| `FluidStack` 的 codec 带 `components` 补丁 | `net/neoforged/neoforge/fluids/FluidStack.java`：`CODEC` 的 `DataComponentPatch.CODEC.optionalFieldOf("components", …)`；`OPTIONAL_STREAM_CODEC` 里的 `DataComponentPatch.STREAM_CODEC` |
| `getCustomRenderer` 的调用条件 | `net/minecraft/client/renderer/entity/ItemRenderer.java` 第 123~157 行（`!model.isCustomRenderer()` 分支） |
| 进 `renderByItem` 前已平移 −0.5 | 同上，第 124 行 `p_115147_.translate(-0.5F, -0.5F, -0.5F);`（在 156 行调用之前） |
| `item/generated` 平面在 z=7.5~8.5 | `net/minecraft/client/renderer/block/model/ItemModelGenerator.java`：`MIN_Z = 7.5F` / `MAX_Z = 8.5F` |
| 物品模型以 `inventory` 变体注册 | `net/minecraft/client/resources/model/ModelBakery.java` 第 175~180、113~115 行 |
| `BakedModelWrapper.applyTransform` 会"脱壳" | `net/neoforged/neoforge/client/model/BakedModelWrapper.java`：`return originalModel.applyTransform(...)` |
| 牛奶流体默认不注册 | `net/neoforged/neoforge/common/NeoForgeMod.java`：`enableMilkFluid = false` + `if (enableMilkFluid) { … }` |
| 药水色 = FluidStack 上的 POTION_CONTENTS | `PotionFluid$PotionFluidType#getTintColor(FluidStack)` 字节码：`FluidStack.getOrDefault(DataComponents.POTION_CONTENTS, …).getColor()` |

