package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity.PressureLevel;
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
import net.neoforged.neoforge.fluids.FluidStack;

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
 * <p>JSON 示例（合成氨）：
 * <pre>{@code
 * {
 *   "type": "synthesis:reactor",
 *   "input_fluids": [
 *     { "fluid": "synthesis:hydrogen", "amount": 500 },
 *     { "fluid": "synthesis:nitrogen", "amount": 250 }
 *   ],
 *   "catalyst": "synthesis:iron_dust",
 *   "min_heat": "seething",
 *   "min_pressure": "high_pressure",
 *   "output_fluids": [ { "fluid": "synthesis:ammonia", "amount": 250 } ],
 *   "processing_time": 150
 * }
 * }</pre>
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
            Codec.INT.optionalFieldOf("processing_time", 100).forGetter(r -> r.processingTime)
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
            return new ReactorRecipe(inputItem, inputCount, inputFluids, minHeat, minPressure,
                    catalyst, catalystDamage, outputItem, outputFluids, processingTime);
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
        }
    };

    // ========== 字段 ==========

    private final Ingredient inputItem;       // 消耗性物品输入（Ingredient.EMPTY = 无）
    private final int inputCount;             // 消耗数量
    private final List<FluidStack> inputFluids;   // 流体输入（与罐位顺序无关，按种类匹配）
    private final BlazeBurnerBlock.HeatLevel minHeat;
    private final PressureLevel minPressure;
    private final Ingredient catalyst;        // 催化剂（Ingredient.EMPTY = 无，物品不消耗）
    private final int catalystDamage;         // 每次反应消耗的催化剂耐久（0 = 不耗耐久）
    private final ItemStack outputItem;       // 物品输出（ItemStack.EMPTY = 无）
    private final List<FluidStack> outputFluids;  // 流体输出（按序填入产物罐）
    private final int processingTime;

    public ReactorRecipe(Ingredient inputItem, int inputCount, List<FluidStack> inputFluids,
                         BlazeBurnerBlock.HeatLevel minHeat, PressureLevel minPressure,
                         Ingredient catalyst, int catalystDamage, ItemStack outputItem,
                         List<FluidStack> outputFluids, int processingTime) {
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

    // ========== 其他访问器 ==========

    public List<FluidStack> inputFluids() { return inputFluids; }
    public BlazeBurnerBlock.HeatLevel minHeat() { return minHeat; }
    public PressureLevel minPressure() { return minPressure; }
    public ItemStack outputItem() { return outputItem; }
    public List<FluidStack> outputFluids() { return outputFluids; }
    public int processingTime() { return processingTime; }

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
