# 注射器（`synthesis:syringe`）设计与实现规格
> **2026-11-08 变更**：用户决定**取消 §9 的 HUD 扎臂动画**（连同 textures/gui/injection_arm.png）。n5 只保留：物品模型（空/满切换）、使用音效、tooltip；不注册任何 GuiLayer。



> 目标版本：Minecraft 1.21.1 / NeoForge 21.1.234 / Create 6.0.10-280 / Java 21
> 本文是**可直接照着写代码**的规格：类名、方法签名、资源路径、JSON 全文都在里面。
> 文中所有 Create / 原版 API 签名均在本仓库依赖的 jar 里核对过（见 §2）。

---

## 0. 决策速览

| # | 决策点 | 结论 | 备注 |
|---|--------|------|------|
| 1 | 药水存哪 | 物品上存 **`DataComponents.POTION_CONTENTS`**（`PotionContents`，自带 Codec，JSON 可序列化）；灌注量存 **`DataComponents.CUSTOM_DATA` 的 `PotionAmount`（int, 0..250）** | 只用一个组件无法表达"半针"，且不想为 1 个 int 新增 DataComponentType |
| 2 | 容量 | **250 mB** | Create 一瓶药水正好 250 mB（已核对字节码常量，见 §2.2），所以 1 瓶 = 1 满针 |
| 3 | 流体能力 | 实现 **`IFluidHandlerItem`**，只接受 `create:potion`，通过 `Capabilities.FluidHandler.ITEM` 注册 | Create 的注液机/物品排水口走的就是这条能力 |
| 4 | 装填路径 | **A. 注液机灌注**（能力）；**B. 手持药水瓶右键**（读 `POTION_CONTENTS`，消耗瓶子返还玻璃瓶） | 两条都要 |
| 5 | 注射效果 | 对使用者自身：`duration = ceil(duration × 1.5)`，`amplifier = amplifier + 1` | 逐条施加，然后清空药水回到空针 |
| 6 | 消耗规则 | 注射后**一律清空药水**（创造模式也一样）；注射器本身不消耗、可重复使用（20 tick 冷却） | 药水瓶路径：一律消耗瓶子并返还玻璃瓶（创造也消耗） |
| 7 | HUD | NeoForge **`RegisterGuiLayersEvent`** 注册常驻层 `LayeredDraw.Layer`，动画只在该层内部按毫秒计时播放 | 0.6 s 三阶段 + `item.bottle.fill_dragonbreath` + 红色微闪 |
| 8 | 模型切换 | 单个物品 + 客户端 `ItemProperties` 自定义谓词 `synthesis:filled` + 模型 `overrides` | 备选方案见 §10.4 |
| 9 | 配方 | `create:deploying`：置物台上的 `minecraft:iron_nugget` + 机械手手持 `synthesis:polyethylene_sheet`（被消耗） | §11 有 JSON 全文 |

---

## 1. 文件总览表（路径 → 作用）

> 路径均相对 `synthesis/`。**"新增"= 本次要创建，"修改"= 只加几行。**

| 文件路径 | 类型 | 作用 |
|----------|------|------|
| `docs/syringe.md` | 新增（本文档） | 设计与实现规格 |
| `src/main/java/com/zhushi/synthesis/SynthesisItems.java` | 修改 | 注册 `SYRINGE` 物品字段 |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeItem.java` | 新增 | 物品本体：组件读写、`use()`（注射）、tooltip、清空逻辑、静态工具方法 |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeFluidHandler.java` | 新增 | `IFluidHandlerItem` 实现，容量 250 mB，只收 `create:potion` |
| `src/main/java/com/zhushi/synthesis/content/syringe/SyringeBottleFilling.java` | 新增 | 游戏总线事件：`PlayerInteractEvent.RightClickItem` 拦截"药水瓶 → 注射器" |
| `src/main/java/com/zhushi/synthesis/client/SyringeHudAnimation.java` | 新增（仅客户端） | HUD 动画状态机（毫秒计时、播放判定） |
| `src/main/java/com/zhushi/synthesis/client/SyringeHudLayer.java` | 新增（仅客户端） | `LayeredDraw.Layer` 实现：手臂+注射器贴图、红闪 |
| `src/main/java/com/zhushi/synthesis/client/SyringeHudTrigger.java` | 新增（仅客户端） | `@EventBusSubscriber(value = Dist.CLIENT)`：右键注射器时触发动画+音效 |
| `src/main/java/com/zhushi/synthesis/SynthesisClientEvents.java` | 修改 | ① `RegisterGuiLayersEvent` 注册 HUD 层；② `FMLClientSetupEvent` 里注册 `ItemProperties` 谓词 |
| `src/main/java/com/zhushi/synthesis/SynthesisMod.java` | 修改 | `registerCapabilities` 里注册 `Capabilities.FluidHandler.ITEM` |
| `src/main/java/com/zhushi/synthesis/SynthesisCreativeTab.java` | 修改 | 创意栏「手持工具」处加入注射器 |
| `src/main/resources/assets/synthesis/textures/item/syringe.png` | 新增 | 空针贴图（16×16） |
| `src/main/resources/assets/synthesis/textures/item/syringe_filled.png` | 新增 | 满针贴图（16×16） |
| `src/main/resources/assets/synthesis/textures/gui/injection_arm.png` | 新增 | HUD 手臂+注射器（128×96，`textures/gui/` 目录当前不存在，需创建） |
| `src/main/resources/assets/synthesis/models/item/syringe.json` | 新增 | 空针模型 + `overrides` 切换 |
| `src/main/resources/assets/synthesis/models/item/syringe_filled.json` | 新增 | 满针模型 |
| `src/main/resources/data/synthesis/recipe/deploying/syringe.json` | 新增 | deploying 配方（`recipe/deploying/` 目录当前不存在，需创建） |
| `src/main/resources/assets/synthesis/lang/zh_cn.json` | 修改 | 名称 + tooltip 文案 |
| `src/main/resources/assets/synthesis/lang/en_us.json` | 修改 | 同上（英文） |

---

## 2. 依赖 API 核对

### 2.1 Create 侧（`com.simibubi.create`）

| API | 签名 | 用途 |
|-----|------|------|
| `PotionFluidHandler.isPotionItem` | `static boolean isPotionItem(ItemStack)` | 判定"这是不是药水瓶类物品"（原版药水/喷溅/滞留） |
| `PotionFluidHandler.getFluidFromPotionItem` | `static FluidStack getFluidFromPotionItem(ItemStack)` | 瓶子 → 250 mB `create:potion` |
| `PotionFluidHandler.getRequiredAmountForFilledBottle` | `static int getRequiredAmountForFilledBottle(ItemStack, FluidStack)` | 灌满一个瓶子需要多少 mB（玻璃瓶 = 250） |
| `PotionFluidHandler.fillBottle` | `static ItemStack fillBottle(ItemStack, FluidStack)` | 流体 → 装好的药水瓶（本设计不用，备着） |
| `PotionFluidHandler.bottleTypeFromItem` | `static PotionFluid.BottleType bottleTypeFromItem(Item)` | 物品 → `REGULAR / SPLASH / LINGERING` |
| `PotionFluid.of` | `static FluidStack of(int amount, PotionContents, PotionFluid.BottleType)` | 用"内容 + 量"造药水流体（**drain 时用这个还原**） |
| `PotionFluid.addPotionToFluidStack` | `static FluidStack addPotionToFluidStack(FluidStack, PotionContents)` | 往已有 FluidStack 上挂药水内容（`PotionFluid.of` 内部就是它） |
| `PotionFluid.PotionFluidType` | `public class`（`AllFluids` 用它注册 `create:potion`） | 严格判定"这是不是 create:potion"用 `instanceof` |
| `PotionFluid.BottleType` | `enum { REGULAR, SPLASH, LINGERING }` | 我们只用 `REGULAR` |
| `GenericItemFilling.fillItem` | `static ItemStack fillItem(Level, int, ItemStack, FluidStack)` | **注液机（Spout）灌注物品走这里**；内部读 `Capabilities.FluidHandler.ITEM` |
| `GenericItemEmptying` | 同上（反向） | **物品排水口**把药水瓶倒成 `create:potion`，是"药水流体来源" |
| `FillingBySpout.fillItem` | `static ItemStack fillItem(Level, int, ItemStack, FluidStack)` | 注液机的入口 |
| `AllFluids.POTION` | `FluidEntry<PotionFluid>` | `create:potion` 的注册项 |

**关键结论**：`GenericItemFilling` 先看 `Capabilities.FluidHandler.ITEM`；如果拿不到能力，才走"药水瓶特殊处理（`fillBottle`）"和 `create:filling` 配方。所以**只要给注射器注册了物品流体能力，注液机就会直接灌注它，不需要写任何 `create:filling` 配方**。

### 2.2 已核对的事实（来自字节码/反编译源）

- `PotionFluidHandler.getFluidFromPotionItem` 与 `getRequiredAmountForFilledBottle` 里的常量都是 **250**（`sipush 250`）→ 一瓶药水 = 250 mB，故 `CAPACITY = 250` 正好是"一瓶"。
- `PotionContents` 是 **record**：`public record PotionContents(Optional<Holder<Potion>> potion, Optional<Integer> customColor, List<MobEffectInstance> customEffects)`；
  可用方法：`getAllEffects()`（`Iterable<MobEffectInstance>`）、`hasEffects()`、`getColor()`、`customEffects()`、`addPotionTooltip(Consumer<Component>, float durationFactor, float tickRate)`。
- `DataComponents.POTION_CONTENTS` 的 Codec 就是 `PotionContents.CODEC` → **JSON/NBT 可序列化**，物品组件直接用它没有任何坑。
- `FluidStack` 实现 `MutableDataComponentHolder` → `fluidStack.get(DataComponents.POTION_CONTENTS)` 可用。
- `IFluidHandlerItem` 只额外要求一个方法：`ItemStack getContainer();`（"能力用完后再读一次容器"）。

### 2.3 原版/NeoForge 侧（客户端相关）

| API | 说明 |
|-----|------|
| `net.neoforged.neoforge.client.event.RegisterGuiLayersEvent` | MOD 总线、仅客户端。`registerAbove(ResourceLocation other, ResourceLocation id, LayeredDraw.Layer layer)` 等 |
| `net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR` | `minecraft:hotbar`，我们把 HUD 层挂在它上面 |
| `net.minecraft.client.gui.LayeredDraw.Layer` | 唯一方法 `void render(GuiGraphics, DeltaTracker)` |
| `GuiGraphics#blit(ResourceLocation, int x, int y, float u, float v, int w, int h, int texW, int texH)` | 直接按原始尺寸贴图 |
| `GuiGraphics#setColor(float,float,float,float)` | 做淡入淡出（用完必须恢复 `1,1,1,1`） |
| `GuiGraphics#fill(int,int,int,int,int argb)` | 红色微闪 |
| `GuiGraphics#guiWidth() / guiHeight()` | 逻辑分辨率 |
| `SoundEvents.BOTTLE_FILL_DRAGONBREATH` | id = `minecraft:item.bottle.fill_dragonbreath`（§9 用它） |
| `SoundEvents.BOTTLE_FILL` | id = `minecraft:item.bottle.fill`（装填音） |
| `ItemProperties.register(Item, ResourceLocation, ItemPropertyFunction)` | 1.21.1 只有这一个 **public** 重载，lambda 是 4 参 `(ItemStack, ClientLevel, LivingEntity, int)` |
| `Player#hasInfiniteMaterials()` | 1.21.1 判断创造模式（不叫 `isCreative` 了） |

---

## 3. 数据模型

### 3.1 两个组件

| 组件 | 类型 | 何时存在 | 说明 |
|------|------|----------|------|
| `DataComponents.POTION_CONTENTS` | `PotionContents` | 针内有药水时 | 存"是什么药水 + 自定义效果 + 颜色" |
| `DataComponents.CUSTOM_DATA` | `CustomData`，键 `PotionAmount`（int） | 针内有药水时 | 存"还剩多少 mB"，0..250 |

> `CUSTOM_DATA` 里如果将来还要放别的键，**清空时只能删 `PotionAmount` 这个键**，不能整个删掉组件（见 §3.4）。
> 用 `CUSTOM_DATA` 而不是新注册 `DataComponentType`，是因为本模组的 `GasCollectorItem` 已经用了同一套写法，风格统一、零注册成本。若团队更想要类型安全，可以换成自定义组件（§3.5）。

### 3.2 状态机

| 状态 | `POTION_CONTENTS` | `PotionAmount` | 贴图 | 能否注射 | 能否继续灌注 |
|------|-------------------|----------------|------|----------|--------------|
| 空针 | 无 | 无（或 0） | `syringe.png` | 否 | 能，任意药水 |
| 半针 | 有 | 1..249 | `syringe_filled.png` | 能（一次用完） | 只能续**同一种**药水 |
| 满针 | 有 | 250 | `syringe_filled.png` | 能 | 不能（返回 0） |

**"满针"是外观概念**：只要 `PotionAmount > 0` 就显示 `syringe_filled`，就是一次可用的剂量。半针和满针注射效果**完全一样**（效果按瓶算，不按 mB 算）。

### 3.3 `SyringeItem` 静态工具方法（规范签名）

```java
public class SyringeItem extends Item {

    /** 容量：250 mB，恰好等于 Create 的一瓶药水 */
    public static final int CAPACITY = 250;
    /** CUSTOM_DATA 里的灌注量键 */
    public static final String AMOUNT_KEY = "PotionAmount";

    // ---------- 组件读写 ----------

    /** 读药水内容；没有就返回 PotionContents.EMPTY（不要返回 null） */
    public static PotionContents getContents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    /** 读灌注量（mB）；没组件返回 0 */
    public static int getAmount(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getInt(AMOUNT_KEY);
    }

    /** 是否可注射：有量 + 有实际效果 */
    public static boolean isCharged(ItemStack stack) {
        return getAmount(stack) > 0 && getContents(stack).hasEffects();
    }

    /**
     * 写入药水。amount <= 0 或 content 无效果时等价于 clear()。
     * amount 会被 clamp 到 0..CAPACITY。
     */
    public static void setPotion(ItemStack stack, PotionContents contents, int amount) {
        int clamped = Mth.clamp(amount, 0, CAPACITY);
        if (clamped <= 0 || contents == null || !contents.hasEffects()) {
            clear(stack);
            return;
        }
        stack.set(DataComponents.POTION_CONTENTS, contents);
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putInt(AMOUNT_KEY, clamped);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** 变回空针：删药水组件 + 只删 PotionAmount 这个键 */
    public static void clear(ItemStack stack) {
        stack.remove(DataComponents.POTION_CONTENTS);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag = data.copyTag();
            if (tag.contains(AMOUNT_KEY)) {
                tag.remove(AMOUNT_KEY);
                if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
                else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            }
        }
    }

    /**
     * 两种药水是否"同一种"：效果列表相同 + 颜色相同即可。
     * 注意 getAllEffects() 是 Iterable，不是 Collection，所以用 Guava 的 ImmutableList.copyOf
     * （MobEffectInstance 自己有 equals）。
     */
    public static boolean samePotion(PotionContents a, PotionContents b) {
        return ImmutableList.copyOf(a.getAllEffects()).equals(ImmutableList.copyOf(b.getAllEffects()))
            && a.customColor().equals(b.customColor());
    }
}
```

> **注意**：`PotionContents#customEffects()` 返回的是 `List<MobEffectInstance>`（内部做了 `Lists.transform`），而 `getAllEffects()` 返回药水自带效果 + 自定义效果的合并。比较时用 `getAllEffects()`，不要用字段。

### 3.4 清空逻辑（必须照做）

变回空针时**两条都要做**：

1. `stack.remove(DataComponents.POTION_CONTENTS)`；
2. 从 `CUSTOM_DATA` 里删掉 `PotionAmount`；如果 `CUSTOM_DATA` 删空了就整个 `remove(DataComponents.CUSTOM_DATA)`（否则会留下一个空的 `{}` 污染 NBT 且 tooltip 判空要写得更啰嗦）。

清空后物品必须**逐字节等于**一个新合成的空针（这是自测项，见 §13）。

### 3.5 备选：给"量"建自定义 `DataComponentType`

如果不想用 `CUSTOM_DATA`：

```java
public static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, SynthesisMod.MOD_ID);
public static final Supplier<DataComponentType<Integer>> POTION_AMOUNT =
        DATA_COMPONENTS.register("potion_amount", () -> DataComponentType.<Integer>builder()
                .persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
```

代价：多一处注册 + 物品默认值（`Item.Properties#component`）。**本设计不采用**，下游照 §3.3 写即可。

---

## 4. 物品注册

`SynthesisItems.java`（在"固体物品 / 粘胶链"附近加，带注释）：

```java
/** 注射器 — 手持式药水注射工具，容量 250 mB，右键对自己注射（时长×1.5、等级+1） */
public static final DeferredItem<SyringeItem> SYRINGE = ITEMS.register("syringe",
        () -> new SyringeItem(new Item.Properties().stacksTo(1)));
```

要点：

- **`stacksTo(1)` 必须**：物品带每件独立状态（药水内容），堆叠会串数据。
- 不加耐久（可重复使用，靠"用完清空"限制）。
- 创意栏：`SynthesisCreativeTab` 的「手持工具」段落里 `output.accept(SynthesisItems.SYRINGE.get());`（紧挨 `GAS_COLLECTOR`）。
- 语言键：`item.synthesis.syringe`。

---

## 5. 流体能力（`IFluidHandlerItem`）

### 5.1 类骨架

```java
package com.zhushi.synthesis.content.syringe;

/**
 * 注射器的物品流体能力。
 * 只接受 create:potion；容量 250 mB。
 * 注意：本类直接改写传入的 ItemStack（NeoForge 物品能力的标准做法，参考 FluidBucketWrapper）。
 */
public class SyringeFluidHandler implements IFluidHandlerItem {

    private final ItemStack container;

    public SyringeFluidHandler(ItemStack container) {
        this.container = container;
    }

    @Override
    public ItemStack getContainer() {
        return container; // 关键：调用方（Create 的注液机）靠它把改完的 stack 写回置物台
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        int amount = SyringeItem.getAmount(container);
        if (amount <= 0) return FluidStack.EMPTY;
        // 用 Create 的工厂还原成带组件的 create:potion
        return PotionFluid.of(amount, SyringeItem.getContents(container), PotionFluid.BottleType.REGULAR);
    }

    @Override
    public int getTankCapacity(int tank) {
        return SyringeItem.CAPACITY; // 250
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return isPotionFluid(stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (!isPotionFluid(resource)) return 0;
        PotionContents incoming = resource.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!incoming.hasEffects()) return 0;              // 水/无效果药水：拒收

        int current = SyringeItem.getAmount(container);
        if (current > 0 && !SyringeItem.samePotion(SyringeItem.getContents(container), incoming)) {
            return 0;                                      // 不混装
        }
        int accepted = Math.min(resource.getAmount(), SyringeItem.CAPACITY - current);
        if (accepted <= 0) return 0;

        if (action.execute()) {
            SyringeItem.setPotion(container, incoming, current + accepted);
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (!isPotionFluid(resource)) return FluidStack.EMPTY;
        // 只肯把"同一种药水"抽给调用方（标准契约：抽出的东西必须和要求的对得上）
        PotionContents requested = resource.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!SyringeItem.samePotion(SyringeItem.getContents(container), requested)) return FluidStack.EMPTY;
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        int current = SyringeItem.getAmount(container);
        if (current <= 0 || maxDrain <= 0) return FluidStack.EMPTY;

        int drained = Math.min(maxDrain, current);
        FluidStack out = PotionFluid.of(drained, SyringeItem.getContents(container),
                PotionFluid.BottleType.REGULAR);
        if (action.execute()) {
            SyringeItem.setPotion(container, SyringeItem.getContents(container), current - drained);
            // setPotion 在 <=0 时自动 clear()，等价于变回空针
        }
        return out;
    }

    /** 只认 create:potion：流体类型是 Create 的药水类型 */
    private static boolean isPotionFluid(FluidStack stack) {
        return !stack.isEmpty()
                && stack.getFluid().getFluidType() instanceof PotionFluid.PotionFluidType;
    }
}
```

> 若 `instanceof PotionFluid.PotionFluidType` 在某些版本上不成立（Create 改内部类），退而求其次：
> `!stack.isEmpty() && stack.get(DataComponents.POTION_CONTENTS) != null`（组合两个判定最稳）。

### 5.2 `fill` 规则表（必须与实现一致）

| 现状 \ 来液 | 空针 | 同种药水（未满） | 同种药水（已满） | 不同种药水 | 非药水（水/油/…） | 无效果药水（水瓶） |
|---|---|---|---|---|---|---|
| 接受量 | `min(量, 250)` | `min(量, 250-当前)` | 0 | 0 | 0 | 0 |
| 组件变化 | 写内容 + 量 | 量累加 | 无 | 无 | 无 | 无 |

- 返回 0 → 注液机不会消耗流体、不会卡住（Create 每 tick 重试，行为是"干等"）。
- 允许"半针续满"，但只允许**同一种**药水（效果列表 + 颜色一致）。
- **注**：不做"不同药水自动倒掉再灌"这种便利逻辑——保持行为可预测。

### 5.3 `drain` 说明

- 用途：物品排水口把注射器里的药水抽回储罐、或其它模组的流体交互。
- 抽干后自动变回空针（`setPotion` 里 `amount <= 0` 分支）。
- 返回的 `FluidStack` 必须用 `PotionFluid.of(...)` 造，**不要** `new FluidStack(AllFluids.POTION.get(), n)`——那样不带 `POTION_CONTENTS`，下游会拿到"无色无效果药水"。

### 5.4 能力注册

`SynthesisMod#registerCapabilities` 里，紧跟在桶能力后面：

```java
// 注射器：物品流体能力（注液机灌注 / 物品排水口抽取都用它）
event.registerItem(Capabilities.FluidHandler.ITEM,
        (stack, ctx) -> new SyringeFluidHandler(stack),
        SynthesisItems.SYRINGE);
```

要点：

- `registerItem` 的第二个参数是"provider"，**每次查询都会新建一个 handler**，`stack` 是查询时的那一份 → handler 直接改写 `stack` 即可，不需要 `getContainer()` 返回一个新对象。
- 必须**只**给注射器注册，不要用 `ITEMS.getEntries()` 通配（会把所有物品变成流体容器）。
- 注册完记得在游戏里验证：手持注射器时，Create 的流体接口/置物台能识别它（`FluidBucketWrapper` 的同类做法已经在本项目里跑通）。

---

## 6. 装填路径 A：注液机灌注 `create:potion`

### 6.1 玩家侧流程

1. 用 Create 的**物品排水口（Item Drain）**把药水瓶倒进储罐 → 罐里得到 `create:potion`（排水口内部走 `GenericItemEmptying` + `PotionFluidHandler`，已核对）。
2. 储罐 → 管道/泵 → **注液机（Spout）**。
3. 注液机下方放**置物台（Depot）**或传送带，把**空针**放上去。
4. 注液机自动灌注：一次 250 mB → 满针；只有 100 mB → 半针（贴图直接变满针外观）。

### 6.2 代码侧发生了什么

```
SpoutBlockEntity → FillingBySpout.fillItem(level, 1000, stack, fluid)
    → GenericItemFilling.fillItem(...)
        → stack.getCapability(Capabilities.FluidHandler.ITEM)  // 命中我们的 handler
        → handler.fill(fluid, SIMULATE) → 得到可接受量
        → handler.fill(fluid, EXECUTE)
        → handler.getContainer() → 写回置物台/传送带
```

所以**不需要**写 `create:filling` 配方，也**不要**重写 `Item#onItemUseFirst` 之类。

### 6.3 边界

| 情况 | 期望 |
|------|------|
| 注液机里是原油/水 | `fill` 返回 0，注射器不变，流体不被消耗 |
| 注射器已满 | 返回 0，置物台上的针不动，注液机也不消耗 |
| 半针 + 同种药水 | 续到 250 |
| 半针 + 不同药水 | 返回 0 |
| 传送带上高速经过 | 一 tick 内完成灌注（Create 会以 1000 为上限调用；我们内部截到 250） |

---

## 7. 装填路径 B：手持药水瓶右键注射器

### 7.1 两种手持组合（必须都覆盖）

| 组合 | 右键时谁先响应 | 处理方式 |
|------|----------------|----------|
| 注射器在**主手**，药水瓶在**副手** | `SyringeItem#use`（主手物品） | `use()` 内部检查副手有没有药水瓶，有就抽药 |
| 药水瓶在**主手**，注射器在**副手** | `PotionItem#use`（会把药水喝掉！） | **必须**用 `PlayerInteractEvent.RightClickItem` 抢在喝之前拦截并取消 |

> 为什么不用 `useOn`：右键空处/方块都走 `use`/`useOn` 两条路，而"喝药水"这件事发生在主手药水的 `use` 里，只能靠事件抢。

### 7.2 事件处理器骨架

```java
package com.zhushi.synthesis.content.syringe;

/** 药水瓶 → 注射器：右键时把药水抽进另一只手的注射器 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID)   // 游戏总线，双端都会收到
public final class SyringeBottleFilling {

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack used = event.getItemStack();
        if (!isPotionBottle(used)) return;            // 只关心"手里点的是药水瓶"

        InteractionHand otherHand = event.getHand() == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack syringe = player.getItemInHand(otherHand);
        if (!(syringe.getItem() instanceof SyringeItem)) return;     // 另一只手不是注射器

        PotionContents contents = used.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!contents.hasEffects()) return;           // 水瓶：不拦，让原版喝

        int current = SyringeItem.getAmount(syringe);
        if (current >= SyringeItem.CAPACITY) return;  // 满了：交给原版（喝掉）
        if (current > 0 && !SyringeItem.samePotion(SyringeItem.getContents(syringe), contents)) {
            return;                                   // 针里是别的药水：不覆盖，交给原版
        }

        // 双端都取消，保证客户端不会先喝一口；逻辑只在服务端跑
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (event.getLevel().isClientSide) return;

        SyringeItem.setPotion(syringe, contents, SyringeItem.CAPACITY);   // 一瓶 = 250 = 满针
        consumeBottle(player, used, event.getHand());
        player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
        // 不手动 swing：取消结果 SUCCESS 本身就会触发挥手动画
    }

    /** 包级可见：SyringeItem#use 里也要用 */
    static boolean isPotionBottle(ItemStack stack) {
        return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION);
    }

    /** 消耗药水瓶并把玻璃瓶还给玩家（创造模式同样消耗——规则统一，见 §8.3） */
    static void consumeBottle(Player player, ItemStack bottle, InteractionHand hand) {
        bottle.shrink(1);
        ItemStack empty = new ItemStack(Items.GLASS_BOTTLE);
        if (bottle.isEmpty()) {
            player.setItemInHand(hand, empty);
        } else if (!player.getInventory().add(empty)) {
            player.drop(empty, false);
        }
    }
}
```

> **为什么双端都 `cancel`**：客户端 `MultiPlayerGameMode.useItem` 里先发 `ServerboundUseItemPacket`，然后调 `CommonHooks.onItemRightClick`；被取消后不会执行 `Item#use`（返回取消结果）。服务端同样在 `ServerPlayerGameMode.useItem` 里先过事件。双端一致取消 = 不会出现"客户端喝了、服务端没喝"。
> **注意**：喷溅/滞留药水也被接受，但只取"效果"（不保留瓶型，`BottleType` 不存）。这是有意简化。

### 7.3 主手注射器时抽药（`SyringeItem#use` 内）

```java
@Override
public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
    ItemStack stack = player.getItemInHand(hand);

    // 已装药 → 注射（细节见 §8.4）
    if (SyringeItem.isCharged(stack)) {
        if (level.isClientSide) return InteractionResultHolder.success(stack);   // 客户端只负责动作
        doInject(level, player, stack);
        return InteractionResultHolder.success(stack);
    }

    // 空针 + 副手药水瓶 → 抽药
    InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    ItemStack off = player.getItemInHand(other);
    if (SyringeBottleFilling.isPotionBottle(off)) {
        PotionContents contents = off.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (contents.hasEffects()) {
            if (!level.isClientSide) {
                SyringeItem.setPotion(stack, contents, SyringeItem.CAPACITY);
                SyringeBottleFilling.consumeBottle(player, off, other);
                player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
            }
            return InteractionResultHolder.success(stack);
        }
    }
    return InteractionResultHolder.pass(stack);
}
```

（`isPotionBottle` / `consumeBottle` 设为 `static` 且包级可见，两处共用，避免复制。）

### 7.4 拒绝情形

| 情形 | 结果 |
|------|------|
| 药水瓶无效果（水瓶） | 不拦截，原版照常喝 |
| 注射器已满 | 不拦截，原版照常喝（玩家不会"点不动"） |
| 针里已有**另一种**药水 | 不拦截（不做"倒掉重灌"），原版照常喝 |
| 另一只手不是注射器 / 是别的物品 | 不拦截 |
| 药水是喷溅/滞留 | 接受（只取效果） |
| 创造模式 | 照常消耗药水瓶（§8.3） |

---

## 8. 注射行为

### 8.1 触发条件

- 右击（`Item#use`），**会先经过方块交互**：对着箱子/工作台等可交互方块右键时，方块优先，不会注射（符合原版习惯）。
- 注射器在任一只手都行。
- `isCharged(stack)` 为真（有量 + 有效果）。

### 8.2 效果计算

对 `PotionContents#getAllEffects()` 里的**每一条**效果：

```
新时长 = max(1, ceil(原时长 × 1.5))            // 单位：tick
新等级 = 原 amplifier + 1                       // 原版内部 amplifier 从 0 开始，即"等级 +1"
```

| 原效果 | 原时长 | 注射后 |
|--------|--------|--------|
| 速度 I（amplifier 0） | 3600 tick（3:00） | 速度 **II**，5400 tick（4:30） |
| 力量 II（amplifier 1） | 1800 tick（1:30） | 力量 **III**，2700 tick（2:15） |
| 生命恢复 I | 900 tick（0:45） | 生命恢复 **II**，1350 tick（1:07） |
| 瞬间治疗 I | 1 tick | 瞬间治疗 **II**，`max(1, ceil(1.5)) = 2` tick（原版按瞬间效果处理，立即生效） |

- 保留原效果的 `ambient / visible / showIcon` 三个标志（从原 `MobEffectInstance` 抄）。
- 不处理 `customColor`（只影响颜色，不影响效果）。
- **施加顺序**：就是 `getAllEffects()` 的迭代顺序；若同一效果出现两次（原版不会），后加的按原版合并规则处理。

### 8.3 副作用与规则（写死，别改）

| 项 | 规则 |
|----|------|
| 自己 vs 别人 | **只对使用者自己**施加（`player.addEffect`），不对准星目标 |
| 负面药水 | 照常施加（剧毒/瞬间伤害会伤到自己）——这是有意的"自伤"设计 |
| 药水消耗 | 注射后**一律清空**（`clear()`），创造模式也一样 |
| 注射器消耗 | **不消耗**，可重复使用 |
| 冷却 | 服务端注射成功后 `player.getCooldowns().addCooldown(this, 20)`（1 秒）。冷却中右键不会有任何响应（客户端也不会触发 HUD，因为事件被冷却拦在前面） |
| 已有更强效果 | 交给原版 `addEffect` 合并（比现有强则替换，弱则忽略），不自造逻辑 |
| 半针 | 一次用完，效果与满针完全一致 |
| 注射后外观 | 立刻变空针贴图（组件被删） |
| 音效 | 服务端：`SoundEvents.BOTTLE_EMPTY`（0.7 音量 / 1.3 音高，`SoundSource.PLAYERS`） |

### 8.4 注射实现

```java
private static void doInject(Level level, Player player, ItemStack syringe) {
    PotionContents contents = SyringeItem.getContents(syringe);
    if (!contents.hasEffects()) { SyringeItem.clear(syringe); return; }

    for (MobEffectInstance base : contents.getAllEffects()) {
        int duration = Math.max(1, (int) Math.ceil(base.getDuration() * 1.5D));
        int amplifier = base.getAmplifier() + 1;
        player.addEffect(new MobEffectInstance(base.getEffect(), duration, amplifier,
                base.isAmbient(), base.isVisible(), base.showIcon()));
    }

    SyringeItem.clear(syringe);                 // 变回空针（§3.4）
    level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_EMPTY,
            SoundSource.PLAYERS, 0.7F, 1.3F);
    player.getCooldowns().addCooldown(syringe.getItem(), 20);
}
```

> `MobEffectInstance` 的 6 参构造在 1.21.1 存在：`(Holder<MobEffect>, int duration, int amplifier, boolean ambient, boolean visible, boolean showIcon)`。

### 8.5 Tooltip 规格

```
注射器
 空（0/250 mB）                      ← 空针，灰色
 250/250 mB                          ← 有药水，灰色
 速度 (03:00)                        ← 原版药水效果列表（PotionContents#addPotionTooltip(tooltip::add, 1.0F, 20.0F)）
 力量 (01:30)
 注射：时长 ×1.5，等级 +1             ← 固定提示行，暗红/紫色，永远显示在最后
```

```java
@Override
public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
    int amount = SyringeItem.getAmount(stack);
    PotionContents contents = SyringeItem.getContents(stack);
    if (amount <= 0 || !contents.hasEffects()) {
        tooltip.add(Component.translatable("item.synthesis.syringe.empty", 0, CAPACITY)
                .withStyle(ChatFormatting.GRAY));
        return;
    }
    tooltip.add(Component.translatable("item.synthesis.syringe.amount", amount, CAPACITY)
            .withStyle(ChatFormatting.GRAY));
    contents.addPotionTooltip(tooltip::add, 1.0F, 20.0F);
    tooltip.add(Component.translatable("item.synthesis.syringe.boost").withStyle(ChatFormatting.DARK_PURPLE));
}
```

---

## 9. HUD 动画（0.6 s，三阶段）

### 9.1 用哪个事件？（`RegisterGuiLayersEvent` vs `RenderGuiLayerEvent`）

| 方案 | 是什么 | 适不适合本需求 |
|------|--------|----------------|
| **`RegisterGuiLayersEvent`**（采用） | MOD 总线，注册一个**常驻的** `LayeredDraw.Layer`，每帧都会被调用 | ✅ 层内部判 `isPlaying()`，不播就 `return`，逻辑最简单；用 `registerAbove(VanillaGuiLayers.HOTBAR, ...)` 保证画在血条/物品栏之上 |
| `RenderGuiLayerEvent.Pre/Post` | 游戏总线，包在**别的层**渲染前后，用来拦截/插入 | ❌ 它是"劫持别人的层"，我们不是要改原版层；用它还得自己判 `getName()`，更绕 |

```java
@SubscribeEvent
public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
    event.registerAbove(
            VanillaGuiLayers.HOTBAR,
            ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "syringe_injection"),
            new SyringeHudLayer());
}
```

放在 `SynthesisClientEvents`（已经是 `@EventBusSubscriber(bus = MOD, value = CLIENT)`），加一个方法即可。

### 9.2 类与职责

**包位置**：三个客户端类都放 `com.zhushi.synthesis.client`
（即 `src/main/java/com/zhushi/synthesis/client/`，与项目的客户端代码分区一致；本任务的落盘范围也划在这里）。
它们需要 `import com.zhushi.synthesis.SynthesisMod` 与 `import com.zhushi.synthesis.content.syringe.SyringeItem`（下面代码块为简洁省略了 import）。

| 类 | 职责 |
|----|------|
| `client.SyringeHudAnimation` | 纯状态：`trigger()` / `isPlaying()` / `elapsedMs()`；不碰渲染 |
| `client.SyringeHudLayer` | 实现 `LayeredDraw.Layer#render(GuiGraphics, DeltaTracker)`：算阶段、画贴图、画红闪、在 280 ms 处播放一次音效 |
| `client.SyringeHudTrigger` | `@EventBusSubscriber(bus = GAME, value = Dist.CLIENT)`：监听 `PlayerInteractEvent.RightClickItem`，手里是**已装药**的注射器时 `SyringeHudAnimation.trigger()` |

**为什么用事件触发、而不是在 `SyringeItem#use` 里直接调 `SyringeHudAnimation`**：
`SyringeItem` 是**双端共用**类；直接引用客户端类会在专用服务器上触发客户端类加载（`NoClassDefFoundError` 风险）。
用 `@EventBusSubscriber(value = Dist.CLIENT)` 的处理器，服务端根本不会加载这个类 —— 干净。
（若团队确认过 `if (level.isClientSide)` 的惰性加载没问题，也可以直接调，但没必要冒险。）

### 9.3 时间轴（总 600 ms，三个阶段各 200 ms）

| 阶段 | 时间 | 画面 | `alpha` | `yOffset`（px） | 音效 / 闪屏 |
|------|------|------|---------|-----------------|-------------|
| ① 针头下压 | 0–200 ms | 从屏幕下沿推上来 | 0 → 1 | +48 → +10（`Mth.lerp`） | — |
| ② 刺入 | 200–400 ms | 停住，微抖 | 1 | +10 → 0 | **280 ms 播 `item.bottle.fill_dragonbreath`**；红闪三角包络，峰值 alpha ≈ 0.35（300 ms 处） |
| ③ 拔出 | 400–600 ms | 收回屏幕下沿并淡出 | 1 → 0 | 0 → +48 | — |

- 600 ms 后 `isPlaying()` 返回 false，层直接不画。
- 计时用 `net.minecraft.Util.getMillis()`（墙钟毫秒）；暂停游戏不影响"播完"，但 0.6 s 太短，忽略。
- 红闪：`GuiGraphics#fill(0, 0, guiWidth, guiHeight, argb)`，`argb = (a << 24) | 0xB00000`，`a = 0.35 × 255 × 三角包络`。

### 9.4 渲染骨架

```java
package com.zhushi.synthesis.client;

public final class SyringeHudAnimation {
    /** 动画总时长：0.6 s */
    public static final long TOTAL_MS = 600L;
    private static volatile long startMs = -1L;

    public static void trigger() { startMs = Util.getMillis(); }
    public static boolean isPlaying() {
        long t = Util.getMillis() - startMs;
        return startMs >= 0 && t >= 0 && t < TOTAL_MS;
    }
    public static long elapsedMs() { return Util.getMillis() - startMs; }
}
```

```java
package com.zhushi.synthesis.client;

public final class SyringeHudLayer implements LayeredDraw.Layer {

    private static final ResourceLocation ARM_TEX =
            ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "textures/gui/injection_arm.png");
    private static final int TEX_W = 128;
    private static final int TEX_H = 96;

    private boolean soundPlayed;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        if (!SyringeHudAnimation.isPlaying()) {
            soundPlayed = false;
            return;
        }
        long t = SyringeHudAnimation.elapsedMs();
        int w = g.guiWidth();
        int h = g.guiHeight();

        float alpha;
        int yOff;
        if (t < 200L) {                                  // ① 下压 + 淡入
            float k = t / 200F;
            alpha = k;
            yOff = (int) Mth.lerp(k, 48F, 10F);
        } else if (t < 400L) {                            // ② 刺入
            float k = (t - 200L) / 200F;
            alpha = 1F;
            yOff = (int) Mth.lerp(k, 10F, 0F);
        } else {                                          // ③ 拔出 + 淡出
            float k = Mth.clamp((t - 400L) / 200F, 0F, 1F);
            alpha = 1F - k;
            yOff = (int) Mth.lerp(k, 0F, 48F);
        }

        int x = w / 2 + 24;
        int y = h - TEX_H + yOff;

        g.setColor(1F, 1F, 1F, alpha);
        g.blit(ARM_TEX, x, y, 0F, 0F, TEX_W, TEX_H, TEX_W, TEX_H);
        g.setColor(1F, 1F, 1F, 1F);                       // ★ 必须恢复，否则后面所有 GUI 都会变淡

        // 刺入红闪：200–400 ms，300 ms 处最亮
        if (t >= 200L && t < 400L) {
            float k = 1F - Math.abs(t - 300F) / 100F;
            int a = (int) (0.35F * 255F * Mth.clamp(k, 0F, 1F));
            g.fill(0, 0, w, h, (a << 24) | 0xB00000);
        }

        // 刺入音效（只播一次）
        if (!soundPlayed && t >= 280L) {
            soundPlayed = true;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.BOTTLE_FILL_DRAGONBREATH, 0.8F, 1.2F);
            }
        }
    }
}
```

> `LayeredDraw.Layer` 是**函数式接口**（只有一个 `render`），但这里写成类是为了保存 `soundPlayed` 字段。
> `GuiGraphics#blit` 的 9 参重载是 `(ResourceLocation, int x, int y, float u, float v, int w, int h, int texW, int texH)`。

### 9.5 触发链路

```
玩家右键（手持满针注射器）
  → 客户端 MultiPlayerGameMode.useItem → CommonHooks.onItemRightClick
  → SyringeHudTrigger#onRightClickItem（Dist.CLIENT）
      → used.getItem() instanceof SyringeItem && isCharged(used) → SyringeHudAnimation.trigger()
  → 同一帧还会走 SyringeItem#use（服务端真正注射）
```

- **不发网络包**：客户端自己就知道"我点了满针"，动画纯表现，与服务端同步无关。
- 冷却中：客户端在发事件之前就因 `ItemCooldowns` 返回 PASS，不会播动画（正好）。
- 空针右键：不播动画（不满足 `isCharged`）。

触发类骨架（客户端专用，服务端不会加载）：

```java
package com.zhushi.synthesis.client;

@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class SyringeHudTrigger {

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().isClientSide) return;
        ItemStack stack = event.getItemStack();
        if (stack.getItem() instanceof SyringeItem && SyringeItem.isCharged(stack)) {
            SyringeHudAnimation.trigger();
        }
    }
}
```

### 9.6 边界

| 情况 | 行为 |
|------|------|
| F1 隐藏 GUI | 不渲染（原版 `Gui#render` 在 `hideGui` 时跳过整个 `layeredDraw`） |
| 打开背包/聊天 | 仍然渲染（`LayeredDraw` 是 HUD 层）——0.6 s 无所谓；若嫌烦，在 `render` 开头加 `if (mc.screen != null) return;` |
| 死亡/换维度 | 0.6 s 内自然结束，不做特殊处理 |
| GUI 缩放 | 按 GUI 逻辑像素画，缩放自动跟随 |
| 贴图缺失 | 会显示紫黑格——验收时先确认 `injection_arm.png` 存在 |
| 与其它 HUD 层顺序 | `registerAbove(HOTBAR)`：画在血条/物品栏之上，不会盖住聊天（聊天层在后面） |
| `DeltaTracker` | 本方案用墙钟，不用它；签名需要就留着 |

### 9.7 贴图规格：`textures/gui/injection_arm.png`

| 属性 | 值 |
|------|-----|
| 尺寸 | **128 × 96**，PNG 带 alpha |
| 构图 | 手臂从**右下**伸入，肘部在画面右侧外；注射器针尖朝**左上**，针尖大约落在 (18, 12) 附近 |
| 色板 | 皮肤 `#E0AC69`（高光 `#F0C08A`、阴影 `#C68642`）；针筒玻璃 `#D9E8EE`（40% 不透明）；药水 `#B03050`；针头/推杆金属 `#C8C8C8` / `#8A8A8A`；描边 `#2B2B2B` |
| 风格 | 像素风，不抗锯齿；允许手臂占满右下 2/3，左上留透明（避免挡准星） |
| 对应动画 | 整张图只做整体位移 + 整体 alpha（不做骨骼/分帧），所以画成"静态一张"即可 |

### 9.8 可选加强（不在本次验收范围）

1. **3 帧横排**：`384×96`，每帧 128 宽，代码按帧号取 `uOffset = frame * 128`。三个阶段各画一帧，手臂能真正"动"起来。若美术后续给这张图，`SyringeHudLayer` 里把 `u` 从 `0F` 改成 `frame * 128F` 即可。
2. **药水颜色**：注册 `RegisterColorHandlersEvent.Item`，用 `PotionContents#getColor()` 给 `syringe_filled` 的 layer0 着色；届时把 `syringe_filled.png` 画成灰白蒙版。

---

## 10. 资源清单（名字严格照抄）

### 10.1 必需文件

| 文件 | 尺寸 | 用途 |
|------|------|------|
| `assets/synthesis/textures/item/syringe.png` | 16×16 | 空针物品贴图 |
| `assets/synthesis/textures/item/syringe_filled.png` | 16×16 | 满针物品贴图（针筒内有药水色） |
| `assets/synthesis/textures/gui/injection_arm.png` | 128×96 | HUD 手臂 + 注射器 |
| `assets/synthesis/models/item/syringe.json` | — | 空针模型 + `overrides` |
| `assets/synthesis/models/item/syringe_filled.json` | — | 满针模型 |
| `data/synthesis/recipe/deploying/syringe.json` | — | deploying 配方 |

### 10.2 物品贴图规格（16×16）

- **共同构图**：注射器斜放，**针尖在右上、推杆在左下**（与原版 `item/generated` 45° 视觉一致），四角留 1px 透明。
- `syringe.png`（空）：针筒内部**透明**（能看见针芯），针筒玻璃 `#D9E8EE` 半透明边线，针头 1px 宽 `#C8C8C8`，推杆 `#4A4A4A`，指托 `#8A8A8A`。
- `syringe_filled.png`（满）：同轮廓，针筒内部填 `#B03050`（药水红紫），其余同上。
- 两图**共用同一轮廓**，只差针筒内部颜色，切换时不会"跳形"。

### 10.3 模型 JSON 全文

`assets/synthesis/models/item/syringe.json`：

```json
{
  "parent": "minecraft:item/generated",
  "textures": {
    "layer0": "synthesis:item/syringe"
  },
  "overrides": [
    {
      "predicate": { "synthesis:filled": 1.0 },
      "model": "synthesis:item/syringe_filled"
    }
  ]
}
```

`assets/synthesis/models/item/syringe_filled.json`：

```json
{
  "parent": "minecraft:item/generated",
  "textures": {
    "layer0": "synthesis:item/syringe_filled"
  }
}
```

**谓词注册**（`SynthesisClientEvents#onClientSetup` 里，`event.enqueueWork` 内）：

```java
event.enqueueWork(() -> ItemProperties.register(
        SynthesisItems.SYRINGE.get(),
        ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "filled"),
        (stack, level, entity, seed) -> SyringeItem.getAmount(stack) > 0 ? 1.0F : 0.0F));
```

要点：

- 谓词 id 必须与 JSON 里的 `predicate` 键**完全一致**（`synthesis:filled`）。
- 1.21.1 里 `ItemProperties.register` 只有一个 public 重载，lambda 是 4 参 `(ItemStack, ClientLevel, LivingEntity, int)`。
- 返回值用 `1.0F / 0.0F` 配阈值 `1.0`（原版判定是 `阈值 <= 实际值`，相等即命中）。
- 必须在客户端 setup 阶段注册，**不能在** `static` 块里。

### 10.4 备选模型方案（不采用，但要知道）

| 方案 | 做法 | 代价 |
|------|------|------|
| **两个物品**（`syringe` / `syringe_filled`） | 装填时替换物品，贴图/模型各一份，零客户端代码 | 注册 1 个物品 + 能力注册 2 个装条目 + 配方/掉落/创造栏都要覆盖两份；`getContainer()` 还得换物品，容易在注液机里出问题 |
| **BEWLR / `IClientItemExtensions`** | 像 `GasCollectorItemExtensions` 那样自定义渲染 | 要写 `BlockEntityWithoutLevelRenderer`，为一个"换贴图"不值当 |
| **`custom_model_data`** | 用组件驱动 | 还得自己同步组件，且没有现成 GUI 属性面板，反而更绕 |

→ 结论：**单物品 + `ItemProperties` + `overrides`** 最省。

### 10.5 语言条目

（下面的片段是**加进现有 `lang/*.json` 对象里的键值对**，不是完整文件。）

`zh_cn.json`：

```json
"item.synthesis.syringe": "注射器",
"item.synthesis.syringe.empty": "空（%s/%s mB）",
"item.synthesis.syringe.amount": "%s/%s mB",
"item.synthesis.syringe.boost": "注射：时长 ×1.5，等级 +1"
```

`en_us.json`：

```json
"item.synthesis.syringe": "Syringe",
"item.synthesis.syringe.empty": "Empty (%s/%s mB)",
"item.synthesis.syringe.amount": "%s/%s mB",
"item.synthesis.syringe.boost": "Injection: duration x1.5, amplifier +1"
```

---

## 11. 配方规格（`create:deploying`）

`data/synthesis/recipe/deploying/syringe.json`：

```json
{
  "type": "create:deploying",
  "ingredients": [
    { "item": "minecraft:iron_nugget" },
    { "item": "synthesis:polyethylene_sheet" }
  ],
  "keep_held_item": false,
  "results": [
    { "id": "synthesis:syringe" }
  ]
}
```

字段说明：

- `ingredients[0]` = **置物台/传送带上被加工的物品**（铁粒 = 针头）。
- `ingredients[1]` = **机械手（Deployer）手持的物品**（聚乙烯片 = 针筒/护套），默认被消耗 → `keep_held_item: false`（默认值，写出来更明确；Create 自带的 `copper_grate_from_deoxidising.json` 就是 `true` 的写法）。
- `results[0]` 用 1.21.1 的 `{ "id": ... }` 格式（Create 6.0.10 自带 deploying 配方都是这个格式，已对照 `data/create/recipe/deploying/cogwheel.json`）。
- 目录 `data/synthesis/recipe/deploying/` 目前**不存在**，需要新建。

> 若以后想改成一出多（例如一次出 1 个针 + 返还 1 个聚乙烯余料），用 `results` 数组加第二项即可。

---

## 12. 实现顺序（建议）

| 步骤 | 做什么 | 检查点 |
|------|--------|--------|
| 1 | `SynthesisItems` 注册 `SYRINGE` + 创意栏 | `./gradlew.bat compileJava` 通过 |
| 2 | `SyringeItem`：组件读写 + tooltip + 空壳 `use` | 客户端 `/give @s synthesis:syringe` 能看到物品、tooltip 正常 |
| 3 | `SyringeFluidHandler` + `SynthesisMod` 能力注册 | 注液机灌注成功（见 §13 第 2 条） |
| 4 | `SyringeBottleFilling` + `use` 里的注射逻辑 | 药水瓶 → 注射器 → 注射自己（§13 第 4、5、6 条） |
| 5 | 贴图 + 模型 + `ItemProperties` | 空/满外观随组件切换 |
| 6 | HUD 三个客户端类 + `RegisterGuiLayersEvent` | 每次注射都能看到 0.6 s 动画 |
| 7 | 配方 JSON | 机械手能做出注射器 |

编译命令（项目根）：

```powershell
cd "D:/MC备份/开发/机械动力：合成与分解/synthesis"
.\gradlew.bat compileJava --console=plain
```

---

## 13. 自测清单（游戏内，逐条打勾）

| # | 步骤 | 期望 |
|---|------|------|
| 1 | `/give @s synthesis:syringe` | 物品名"注射器"，tooltip 显示"空（0/250 mB）" |
| 2 | 注液机 + 储罐（装有 `create:potion`）灌注置物台上的空针 | 一次灌满 250 mB，贴图变满针；储罐减少 250 mB |
| 3 | 储罐里只给 100 mB 再灌 | 半针（仍显示满针外观），可注射 |
| 4 | 主手注射器、副手药水瓶，右键 | 药水进针（满 250），副手变玻璃瓶，有装瓶音 |
| 5 | 主手药水瓶、副手注射器，右键 | 同上（**药水必须没被喝掉**） |
| 6 | 对着空气右键满针 | 效果时长 ×1.5、等级 +1；针变空；手臂动画播放（0.6 s）；有 `fill_dragonbreath` 音 + 红闪 |
| 7 | 注射瞬间看物品栏图标 | 立刻从 `syringe_filled` 变回 `syringe` |
| 8 | 用同样的空针再打一次 | 能灌注、能再注射（可重复使用） |
| 9 | 用原油/水的注液机灌 | 灌不进去，流体也不被消耗 |
| 10 | 半针已装 A 药水，再灌 B 药水 | 灌不进去（不混装） |
| 11 | 创造模式注射 | 针变空（照样消耗药水），注射器不消失 |
| 12 | 注射后 1 秒内再点右键 | 无响应（冷却），HUD 不播第二次 |
| 13 | 水瓶 → 注射器 | 不拦截，正常喝水（注射器不变） |
| 14 | 机械手 deploying 配方 | 铁粒 + 聚乙烯片 → 注射器 |

---

## 14. 风险与已知取舍

| 风险 | 说明 / 缓解 |
|------|-------------|
| `PotionFluid.PotionFluidType` 判定失效 | Create 若改内部类，`instanceof` 可能失效；退路是"流体带 `POTION_CONTENTS` 组件即视为药水"（§5.1 注） |
| 注液机不识别物品 | 优先检查：`stacksTo(1)` 是否漏了、能力是否真的只注册给注射器、`getContainer()` 是否返回同一个 stack |
| 半针/满针效果一样 | 有意为之：效果按"瓶"算，mB 只表示"还有没有药" |
| 负面药水自伤 | 有意为之；若将来要做"注射器只打增益"，在 `doInject` 里过滤 `MobEffectCategory` 即可 |
| HUD 贴图缺失 → 紫黑格 | 验收前先确认 `textures/gui/injection_arm.png` 落盘 |
| 客户端 `setColor` 忘记恢复 | 会让之后所有 GUI（含物品栏）都半透明 —— §9.4 代码里已标 ★ |
| 专用服务器加载客户端类 | 已用 `@EventBusSubscriber(value = Dist.CLIENT)` 隔离，`SyringeItem` 里不引用任何客户端类 |
| 药水内容组件被其它模组覆盖 | 我们只在 `fill` / 右键装填时写 `POTION_CONTENTS`，不与原版 `PotionItem` 共用物品，冲突面很小 |

---

## 15. 验收对照（本文档 vs 需求）

| 需求 | 落在哪 |
|------|--------|
| 容量 250 mB | §0 表 2、§3.3 `CAPACITY`、§5.1 |
| DataComponent / 流体能力方案 | §3.1（`POTION_CONTENTS` + `CUSTOM_DATA.PotionAmount`）、§5（`IFluidHandlerItem`） |
| 注液机装填路径 | §6 |
| 药水瓶装填路径 | §7 |
| 效果计算（×1.5 / +1） | §8.2 |
| HUD 动画方案 | §9（`RegisterGuiLayersEvent` + `LayeredDraw.Layer`） |
| 纹理与模型文件名清单 | §1 表的资源段 + §10.1 |
| 配方规格 | §11 |
