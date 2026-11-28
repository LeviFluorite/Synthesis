package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity.PressureLevel;
import com.zhushi.synthesis.util.ChemUnits;
import com.zhushi.synthesis.util.FluidEquivalence;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 反应器配方 — 数据包 JSON 驱动（{@code synthesis:reactor}）。
 *
 * <p>每个配方需要同时满足：
 * <ul>
 *   <li>物品输入（上方漏斗注入，消耗性，可省略）</li>
 *   <li>催化剂（催化剂槽，不消耗，可省略）</li>
 *   <li>流体输入（按顺序对应反应器储罐 y=-1、y=-2，最多 2 个）</li>
 *   <li>最低热源（烈焰人燃烧室在最下方）</li>
 *   <li>最低压力等级（由 RPM 提供：idle / pressurized≤64 / high_pressure&gt;64）</li>
 * </ul>
 * 产物：流体按序输出到 y=-3、y=-4 储罐，物品进物品输出槽。
 *
 * <h2>配方格式（v2：按 mol 声明、物态无关）</h2>
 * <p>新配方一律用 {@code input_mols} / {@code output_mols}，单位是<b>物质的量</b>，
 * 不绑定气体 / 液化气（详见 {@link MolFluid} 与 {@code docs/化学计量规范.md}）：</p>
 * <pre>{@code
 * {
 *   "type": "synthesis:reactor",
 *   "input_mols": [
 *     { "fluid": "synthesis:nitrogen", "mol": 0.1 },
 *     { "fluid": "synthesis:hydrogen", "mol": 0.3 }
 *   ],
 *   "output_mols": [ { "fluid": "synthesis:ammonia", "mol": 0.2 } ],
 *   "catalyst": { "item": "synthesis:iron_dust" },
 *   "min_heat": "seething",
 *   "min_pressure": "high_pressure",
 *   "processing_time": 60
 * }
 * }</pre>
 *
 * <p><b>物态换算</b>：机器按罐里<b>实际流体</b>把 mol 折算成 mB
 * （{@link ChemUnits#mBForMol}）。同一条配方喂气体（0.1 mol N₂ = 2,240 mB）与喂液化气
 * （0.1 mol 液氮 ≈ 3 mB）消耗的物质的量相同、体积差 2~3 个数量级；
 * 匹配时通过 {@link FluidEquivalence} 接受配方声明物质的任一物态变体。
 * 产出<b>按配方声明的 fluid 原样产出</b>（声明气体就产气体，声明液化气就产液化气）。</p>
 *
 * <p><b>向后兼容</b>：旧字段 {@code input_fluids} / {@code output_fluids}（mB）仍然可用，
 * 旧数据包无需改动即可加载，匹配仍是「同种流体 + 足量 mB」的旧语义；
 * 若新旧字段同时出现，<b>以 mol 为准</b>（旧流体字段被忽略）。</p>
 */
public class ReactorRecipe implements Recipe<SingleRecipeInput> {

    /** 压力等级 JSON："idle" / "pressurized" / "high_pressure" */
    public static final Codec<PressureLevel> PRESSURE_CODEC = Codec.STRING.xmap(
            s -> switch (s.toLowerCase(Locale.ROOT)) {
                case "pressurized" -> PressureLevel.PRESSURIZED;
                case "high_pressure" -> PressureLevel.HIGH_PRESSURE;
                default -> PressureLevel.IDLE;
            },
            p -> p.name);

    // ========== 编解码 ==========

    public static final MapCodec<ReactorRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            Ingredient.CODEC.optionalFieldOf("input_item", Ingredient.EMPTY).forGetter(r -> r.inputItem),
            Codec.INT.optionalFieldOf("input_count", 1).forGetter(r -> r.inputCount),
            SynthesisRecipes.FLUID_STACK_CODEC.listOf().optionalFieldOf("input_fluids", List.of())
                    .forGetter(r -> r.inputFluids),
            SynthesisRecipes.HEAT_LEVEL_CODEC.optionalFieldOf("min_heat", BlazeBurnerBlock.HeatLevel.NONE)
                    .forGetter(r -> r.minHeat),
            PRESSURE_CODEC.optionalFieldOf("min_pressure", PressureLevel.IDLE).forGetter(r -> r.minPressure),
            Ingredient.CODEC.optionalFieldOf("catalyst", Ingredient.EMPTY).forGetter(r -> r.catalyst),
            Codec.INT.optionalFieldOf("catalyst_damage", 0).forGetter(r -> r.catalystDamage),
            SynthesisRecipes.ITEM_STACK_CODEC.optionalFieldOf("output_item", ItemStack.EMPTY)
                    .forGetter(r -> r.outputItem),
            SynthesisRecipes.FLUID_STACK_CODEC.listOf().optionalFieldOf("output_fluids", List.of())
                    .forGetter(r -> r.outputFluids),
            Codec.INT.optionalFieldOf("processing_time", 100).forGetter(r -> r.processingTime),
            MolFluid.CODEC.listOf().optionalFieldOf("input_mols", List.of()).forGetter(r -> r.inputMols),
            MolFluid.CODEC.listOf().optionalFieldOf("output_mols", List.of()).forGetter(r -> r.outputMols)
    ).apply(inst, ReactorRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReactorRecipe> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ReactorRecipe decode(RegistryFriendlyByteBuf buf) {
            Ingredient inputItem = Ingredient.CONTENTS_STREAM_CODEC.decode(buf);
            int inputCount = buf.readVarInt();
            List<FluidStack> inputFluids = FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
            BlazeBurnerBlock.HeatLevel minHeat = buf.readEnum(BlazeBurnerBlock.HeatLevel.class);
            PressureLevel minPressure = buf.readEnum(PressureLevel.class);
            Ingredient catalyst = Ingredient.CONTENTS_STREAM_CODEC.decode(buf);
            int catalystDamage = buf.readVarInt();
            ItemStack outputItem = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            List<FluidStack> outputFluids = FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
            int processingTime = buf.readVarInt();
            List<MolFluid> inputMols = MolFluid.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
            List<MolFluid> outputMols = MolFluid.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
            return new ReactorRecipe(inputItem, inputCount, inputFluids, minHeat, minPressure,
                    catalyst, catalystDamage, outputItem, outputFluids, processingTime, inputMols, outputMols);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ReactorRecipe recipe) {
            Ingredient.CONTENTS_STREAM_CODEC.encode(buf, recipe.inputItem);
            buf.writeVarInt(recipe.inputCount);
            FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, recipe.inputFluids);
            buf.writeEnum(recipe.minHeat);
            buf.writeEnum(recipe.minPressure);
            Ingredient.CONTENTS_STREAM_CODEC.encode(buf, recipe.catalyst);
            buf.writeVarInt(recipe.catalystDamage);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, recipe.outputItem);
            FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, recipe.outputFluids);
            buf.writeVarInt(recipe.processingTime);
            MolFluid.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, recipe.inputMols);
            MolFluid.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, recipe.outputMols);
        }
    };

    // ========== 字段 ==========

    private final Ingredient inputItem;       // 消耗性物品输入（Ingredient.EMPTY = 无）
    private final int inputCount;             // 消耗数量
    private final List<FluidStack> inputFluids;   // 旧格式：流体输入 mB（与罐位顺序无关，按种类匹配）
    private final BlazeBurnerBlock.HeatLevel minHeat;
    private final PressureLevel minPressure;
    private final Ingredient catalyst;        // 催化剂（Ingredient.EMPTY = 无，物品不消耗）
    private final int catalystDamage;         // 每次反应消耗的催化剂耐久（0 = 不耗耐久）
    private final ItemStack outputItem;       // 物品输出（ItemStack.EMPTY = 无）
    private final List<FluidStack> outputFluids;  // 旧格式：流体输出 mB（按序填入产物罐）
    private final int processingTime;
    /** 新格式：按 mol 声明的输入（非空时优先于 {@link #inputFluids}） */
    private final List<MolFluid> inputMols;
    /** 新格式：按 mol 声明的输出（非空时优先于 {@link #outputFluids}） */
    private final List<MolFluid> outputMols;

    /** mol → 配方声明物态 mB 的缓存（配方对象跨 tick 复用，懒算一次即可） */
    @Nullable
    private List<FluidStack> derivedInputFluids;
    @Nullable
    private List<FluidStack> derivedOutputFluids;

    public ReactorRecipe(Ingredient inputItem, int inputCount, List<FluidStack> inputFluids,
                         BlazeBurnerBlock.HeatLevel minHeat, PressureLevel minPressure,
                         Ingredient catalyst, int catalystDamage, ItemStack outputItem,
                         List<FluidStack> outputFluids, int processingTime,
                         List<MolFluid> inputMols, List<MolFluid> outputMols) {
        this.inputItem = inputItem;
        this.inputCount = inputCount;
        this.inputFluids = inputFluids;
        this.minHeat = minHeat;
        this.minPressure = minPressure;
        this.catalyst = catalyst;
        this.catalystDamage = catalystDamage;
        this.outputItem = outputItem;
        this.outputFluids = outputFluids;
        this.processingTime = processingTime;
        this.inputMols = inputMols;
        this.outputMols = outputMols;
    }

    // ========== 物品输入 ==========

    public boolean hasInputItem() { return !inputItem.isEmpty(); }
    public int inputItemCount() { return inputCount; }
    public Ingredient inputIngredient() { return inputItem; }

    /** 校验输入槽物品（消耗性原料） */
    public boolean inputItemMatches(ItemStack stack) {
        return !stack.isEmpty() && inputItem.test(stack) && stack.getCount() >= inputCount;
    }

    /** JEI 展示用物品输入（空 = 无物品输入） */
    public ItemStack inputItem() { return display(inputItem, inputCount); }

    // ========== 催化剂 ==========

    public boolean hasCatalyst() { return !catalyst.isEmpty(); }
    public Ingredient catalystIngredient() { return catalyst; }

    /** 每次反应消耗的催化剂耐久（0 = 催化剂不损耐久） */
    public int catalystDamage() { return catalystDamage; }

    /** 校验催化剂槽物品（物品本身不消耗，可配置按耐久消耗） */
    public boolean catalystMatches(ItemStack stack) {
        return !stack.isEmpty() && catalyst.test(stack);
    }

    /** JEI 展示用催化剂物品（空 = 无催化剂） */
    public ItemStack catalystItem() { return display(catalyst, 1); }

    private static ItemStack display(Ingredient ingredient, int count) {
        if (ingredient.isEmpty()) return ItemStack.EMPTY;
        ItemStack[] items = ingredient.getItems();
        return items.length == 0 ? ItemStack.EMPTY : items[0].copyWithCount(count);
    }

    // ========== 访问器 ==========

    /** 是否使用了 v2 的 mol 格式（任一方向的 mol 列表非空）。 */
    public boolean usesMolFormat() { return !inputMols.isEmpty() || !outputMols.isEmpty(); }

    /** 新格式：输入流体需求（mol）。旧格式配方返回空列表。 */
    public List<MolFluid> inputMols() { return inputMols; }

    /** 新格式：输出流体（mol）。旧格式配方返回空列表。 */
    public List<MolFluid> outputMols() { return outputMols; }

    /** 输入流体需求的条数（mol 优先；用于「需求数 &gt; 输入罐数」的快速否决）。 */
    public int inputFluidDemandCount() {
        return inputMols.isEmpty() ? inputFluids.size() : inputMols.size();
    }

    /**
     * 流体输入（旧格式语义：mB）。
     *
     * <p>mol 配方会按<b>配方声明的物态</b>把 mol 折算成 mB 后返回（仅供旧调用方 / 显示；
     * 机器匹配请用 {@link #matchFluidInputs(List)}，它才能接受物态变体）。</p>
     */
    public List<FluidStack> inputFluids() {
        if (inputMols.isEmpty()) return inputFluids;
        if (derivedInputFluids == null) derivedInputFluids = toFluidStacks(inputMols);
        return derivedInputFluids;
    }

    /**
     * 流体输出（mB）。
     *
     * <p>mol 配方按<b>配方声明的 fluid</b>产出（规范态，或作者显式写的液化态），
     * 折算得到本次要写入产物罐的 FluidStack 列表；旧格式原样返回。
     * 产物罐写入 / 空间检查都继续走本方法，机器侧不需要感知 mol。</p>
     */
    public List<FluidStack> outputFluids() {
        if (outputMols.isEmpty()) return outputFluids;
        if (derivedOutputFluids == null) derivedOutputFluids = toFluidStacks(outputMols);
        return derivedOutputFluids;
    }

    /** mol 列表 → 声明物态的 mB 流体堆（取整；mB 为 0 的项丢弃）。 */
    private static List<FluidStack> toFluidStacks(List<MolFluid> mols) {
        List<FluidStack> result = new ArrayList<>(mols.size());
        for (MolFluid entry : mols) {
            int amount = ChemUnits.mBForMol(entry.fluid(), entry.mol());
            if (amount > 0) result.add(new FluidStack(entry.fluid(), amount));
        }
        return List.copyOf(result);
    }

    /**
     * 换算入口：某流体在<b>其自身物态</b>下 mol → mB（与 {@link ChemUnits#mBForMol} 同口径）。
     *
     * <p>配方作者 / JEI / 机器诊断都可以用它验证「0.1 mol 氮气 = 2,240 mB，0.1 mol 液氮 ≈ 3 mB」。</p>
     */
    public static int mBFor(Fluid fluid, double mol) {
        return ChemUnits.mBForMol(fluid, mol);
    }

    /**
     * 按「罐里实际流体」把本配方的 mol 输入需求折算成 mB 清单（只含与该流体等价的条目）。
     *
     * <p>这是 {@link #matchFluidInputs(List)} 的单罐视角：诊断 / 护目镜 / 调试想知道
     * 「这一罐流体按当前物态还差多少 mB」时用它；真正的多罐分配与消耗仍走
     * {@link #matchFluidInputs(List)}。</p>
     */
    public List<FluidStack> inputTanksFor(Fluid actualFluid) {
        List<FluidStack> result = new ArrayList<>();
        for (MolFluid demand : inputMols) {
            if (!FluidEquivalence.isEquivalent(actualFluid, demand.fluid())) continue;
            int amount = ChemUnits.mBForMol(actualFluid, demand.mol());
            if (amount > 0) result.add(new FluidStack(actualFluid, amount));
        }
        return List.copyOf(result);
    }

    // ========== 流体匹配（v2：mol + 物态变体） ==========

    /** 一条流体需求的实际抽取方案：从哪个输入罐抽、抽多少 mB。 */
    public record FluidDraw(int tank, int amountMb) {}

    /**
     * 按输入罐内容匹配流体需求，返回每个需求对应的抽取方案。
     *
     * <p><b>mol 配方</b>：对每条需求，在罐里找与该需求<b>同一规范物质</b>的流体
     * （气体 / 液化气任一物态都接受，见 {@link FluidEquivalence#isEquivalent}），
     * 按罐里<b>实际物态</b>把 mol 折算成 mB（{@link ChemUnits#mBForMol}），
     * 罐里 mol 足够即匹配，抽取量就是折算出的 mB。</p>
     *
     * <p><b>旧 mB 配方</b>：保持原语义——同种流体且 mB 足量。</p>
     *
     * @param tankContents 输入罐内容（长度 = 输入罐数，空罐给 {@link FluidStack#EMPTY}）
     * @return 与需求同序的抽取方案；任一需求匹配不上返回 {@code null}
     */
    @Nullable
    public List<FluidDraw> matchFluidInputs(List<FluidStack> tankContents) {
        int demands = inputFluidDemandCount();
        if (demands > tankContents.size()) return null;
        boolean[] used = new boolean[tankContents.size()];
        List<FluidDraw> draws = new ArrayList<>(demands);

        if (!inputMols.isEmpty()) {
            // v2：mol 匹配（接受物态变体）
            for (MolFluid demand : inputMols) {
                int chosenTank = -1;
                int chosenMb = 0;
                for (int i = 0; i < tankContents.size(); i++) {
                    if (used[i]) continue;
                    FluidStack inTank = tankContents.get(i);
                    if (inTank.isEmpty()) continue;
                    if (!FluidEquivalence.isEquivalent(inTank.getFluid(), demand.fluid())) continue;
                    // 按罐里实际物态折算：同一条 mol 需求，气体要几千 mB、液化气只要几 mB
                    int needed = ChemUnits.mBForMol(inTank.getFluid(), demand.mol());
                    if (needed <= 0 || inTank.getAmount() < needed) continue;
                    chosenTank = i;
                    chosenMb = needed;
                    break;
                }
                if (chosenTank < 0) return null;
                used[chosenTank] = true;
                draws.add(new FluidDraw(chosenTank, chosenMb));
            }
            return List.copyOf(draws);
        }

        // v1：旧 mB 匹配（同种流体 + 足量）
        for (FluidStack need : inputFluids) {
            int chosenTank = -1;
            for (int i = 0; i < tankContents.size(); i++) {
                if (used[i]) continue;
                FluidStack inTank = tankContents.get(i);
                if (!inTank.isEmpty() && FluidStack.isSameFluid(inTank, need)
                        && inTank.getAmount() >= need.getAmount()) {
                    chosenTank = i;
                    break;
                }
            }
            if (chosenTank < 0) return null;
            used[chosenTank] = true;
            draws.add(new FluidDraw(chosenTank, need.getAmount()));
        }
        return List.copyOf(draws);
    }

    // ========== JEI 展示条目 ==========

    /**
     * JEI 展示条目：配方声明的流体 + 该条目的 mol + 按该物态折算的 mB。
     *
     * <p>mol 格式直接用声明的 mol；旧 mB 格式用 {@link ChemUnits#molOf} 反算 mol，
     * mB 保持原始值（不重新取整）。JEI 用 {@code X mol}（主）+ {@code ≈ Y mB（物态）}（副）
     * 同时展示，并通过 {@link FluidEquivalence#phaseVariant} 补一行另一物态的体积。</p>
     */
    public record FluidDisplay(Fluid fluid, double mol, int amountMb) {}

    public List<FluidDisplay> displayInputs() {
        return toDisplays(inputMols, inputFluids);
    }

    public List<FluidDisplay> displayOutputs() {
        return toDisplays(outputMols, outputFluids);
    }

    private static List<FluidDisplay> toDisplays(List<MolFluid> mols, List<FluidStack> legacyStacks) {
        List<FluidDisplay> result = new ArrayList<>();
        if (!mols.isEmpty()) {
            for (MolFluid entry : mols) {
                result.add(new FluidDisplay(entry.fluid(), entry.mol(),
                        ChemUnits.mBForMol(entry.fluid(), entry.mol())));
            }
            return List.copyOf(result);
        }
        for (FluidStack stack : legacyStacks) {
            result.add(new FluidDisplay(stack.getFluid(), ChemUnits.molOf(stack), stack.getAmount()));
        }
        return List.copyOf(result);
    }

    // ========== 其他访问器 ==========

    public BlazeBurnerBlock.HeatLevel minHeat() { return minHeat; }
    public PressureLevel minPressure() { return minPressure; }
    public ItemStack outputItem() { return outputItem; }
    public int processingTime() { return processingTime; }

    /**
     * 配方隐含的<b>最小转速</b>（RPM，需求 #32 的速率方程用）。
     *
     * <p>数据包格式里<b>没有</b>独立的「最小转速」字段（{@code min_rpm}），所以按现有
     * {@code min_pressure} 等级映射默认阈值；以后若加 {@code min_rpm} 字段，只需改这一个方法，
     * 机器侧 / JEI / 护目镜都走它，不会出现两套阈值：</p>
     * <ul>
     *   <li>{@code idle}（无压力要求）→ {@code 0}：转速不参与速率方程，f_pressure 恒 1.0；</li>
     *   <li>{@code pressurized} → {@code 32} RPM（需求里给的默认值）：低于 32 视为「条件不足」，
     *       反应极慢（×0.001）；</li>
     *   <li>{@code high_pressure} → {@code 65} RPM：取「严格大于 64」的整数档，与
     *       {@link ReactorBlockEntity.PressureLevel} 的既有边界（{@code PRESSURIZED_THRESHOLD = 64}，
     *       &gt;64 才算高压）对齐 —— 这样不会出现「速率已按 f=1.0 跑，但完成瞬间
     *       {@link #pressureMatches} 仍为 false」的 64.0 RPM 死循环。</li>
     * </ul>
     *
     * <p>速率方程的完整口径见 {@code com.zhushi.synthesis.content.reactor.ReactorRate}。</p>
     */
    public float minRpm() {
        return switch (minPressure) {
            case PRESSURIZED -> 32f;
            case HIGH_PRESSURE -> 65f;
            default -> 0f;
        };
    }

    /**
     * 热量匹配（需求 #28）：反应釜的有效热等级只会是 NONE / KINDLED / SEETHING 三档
     * （见 {@code ReactorBlockEntity#detectHeat()} 与 {@code ReactorData#detectHeat()}）：
     * <ul>
     *   <li>无热（含被动热：未点燃/无燃料的燃烧室等）→ 只满足 {@code min_heat = none}；</li>
     *   <li>普通加热（燃烧中的燃烧室，findHeat == 1）→ 满足 none / kindled；</li>
     *   <li>超级加热（SEETHING 燃烧室，findHeat >= 2）→ 全部满足。</li>
     * </ul>
     * 被动热不会以任何 HeatLevel 传进来（已按无热处理），所以这里沿用
     * {@link BlazeBurnerBlock.HeatLevel#isAtLeast} 即可，不需要额外判断。
     */
    public boolean heatMatches(BlazeBurnerBlock.HeatLevel current) {
        return current.isAtLeast(minHeat);
    }

    public boolean pressureMatches(PressureLevel current) {
        return current.ordinal() >= minPressure.ordinal();
    }

    // ========== Recipe 接口 ==========
    // 反应器通过 RecipeManager.getAllRecipesFor 遍历匹配，不走原版容器匹配。

    @Override
    public boolean matches(SingleRecipeInput recipeInput, Level level) { return false; }

    @Override
    public ItemStack assemble(SingleRecipeInput recipeInput, HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return true; }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public RecipeSerializer<?> getSerializer() { return SynthesisRecipes.REACTOR_SERIALIZER.get(); }

    @Override
    public RecipeType<?> getType() { return SynthesisRecipes.REACTOR_TYPE.get(); }

    // ========== 序列化器 ==========

    public static class Serializer implements RecipeSerializer<ReactorRecipe> {
        @Override
        public MapCodec<ReactorRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ReactorRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
