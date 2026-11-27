package com.zhushi.synthesis.recipe;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.Arrays;
import java.util.List;

/**
 * 分馏配方 — 数据包 JSON 驱动（{@code synthesis:distillation}）。
 *
 * <p>JSON 示例：
 * <pre>{@code
 * {
 *   "type": "synthesis:distillation",
 *   "input": { "fluid": "#c:crude_oil", "amount": 100 },   // 或 { "item": "minecraft:coal", "count": 1 }
 *   "heat": "kindled",                                      // none / kindled / seething，可省（默认 none）
 *   "top":    { "fluid": "synthesis:petroleum_gas", "amount": 100 },
 *   "middle": { "fluid": "synthesis:light_oil", "amount": 50 },
 *   "bottom": { "item": "synthesis:paraffin", "count": 1 }, // 产物可为流体或物品，均可省略
 *   "processing_time": 20
 * }
 * }</pre>
 *
 * 产物层位：top → Y+3，middle → Y+2，bottom → Y+1；物品产物进控制器物品输出槽。
 */
public class DistillationRecipe implements Recipe<SingleRecipeInput> {

    // ========== 产物（上/中/下层），内存表示 ==========

    /** 三元输出：上层/中层/下层（对应 Y+3/Y+2/Y+1）。content 为 Fluid 或 Item。 */
    public record Fraction(Object content, int amount) {
        public boolean isItem() { return content instanceof net.minecraft.world.item.Item; }
        public boolean isEmpty() { return amount <= 0 || content == null; }
        public Fluid asFluid() { return (Fluid) content; }
        public net.minecraft.world.item.Item asItem() { return (net.minecraft.world.item.Item) content; }
        public FluidStack toFluidStack() { return new FluidStack((Fluid) content, amount); }
        public ItemStack toItemStack() { return new ItemStack((net.minecraft.world.item.Item) content, amount); }

        public static Fraction none() { return new Fraction(null, 0); }
        public static Fraction fluid(Fluid fluid, int amount) { return new Fraction(fluid, amount); }
        public static Fraction item(net.minecraft.world.item.Item item, int amount) { return new Fraction(item, amount); }
    }

    // ========== 输入 ==========

    /** 输入类型（流体或物品，二选一） */
    public sealed interface Input permits FluidInput, ItemInput {}

    /** 流体输入：{"fluid": "synthesis:xxx" 或 "#c:tag" 或 [列表], "amount": n} */
    public record FluidInput(HolderSet<Fluid> fluids, int amount) implements Input {
        public static final MapCodec<FluidInput> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                SynthesisRecipes.FLUID_HOLDER_SET_CODEC.fieldOf("fluid").forGetter(FluidInput::fluids),
                Codec.INT.fieldOf("amount").forGetter(FluidInput::amount)
        ).apply(inst, FluidInput::new));

        public boolean test(FluidStack stack) {
            return !stack.isEmpty()
                    && stack.getAmount() >= amount
                    && fluids.contains(stack.getFluid().builtInRegistryHolder());
        }

        /** JEI 展示用代表流体（集合中第一个） */
        public Fluid displayFluid() {
            return fluids.stream().findFirst().map(Holder::value).orElse(Fluids.EMPTY);
        }
    }

    /** 物品输入：{"item": "minecraft:coal", "count": 1}（count 可省） */
    public record ItemInput(Ingredient ingredient, int count) implements Input {
        /**
         * 注意：这里不能直接用 {@code Ingredient.CODEC.fieldOf("item")}。
         * 1.21.1 的 {@code Ingredient.CODEC} 会把字段值当成「配料对象/数组」解析，
         * 而我们的 JSON 写的是 {@code "item": "minecraft:coal"}（字符串 id），
         * 于是报 {@code Not a JSON array / Not a JSON object} 导致整条配方解析失败
         * （焦炭/粗煤气那条分馏链曾因此从 JEI 消失）。
         * 改为按注册名取 {@link net.minecraft.core.Holder<Item>}，再包成单物品 Ingredient。
         */
        public static final MapCodec<ItemInput> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.holderByNameCodec()
                        .fieldOf("item")
                        .forGetter(ii -> ii.ingredient().getItems()[0].getItemHolder()),
                Codec.INT.optionalFieldOf("count", 1).forGetter(ItemInput::count)
        ).apply(inst, (holder, count) -> new ItemInput(Ingredient.of(holder.value()), count)));

        public boolean test(ItemStack stack) {
            return !stack.isEmpty() && ingredient.test(stack) && stack.getCount() >= count;
        }

        /** JEI 展示用物品列表（支持标签/多候选，附数量） */
        public List<ItemStack> displayStacks() {
            return Arrays.stream(ingredient.getItems())
                    .map(s -> s.copyWithCount(count))
                    .toList();
        }
    }

    public static final Codec<Input> INPUT_CODEC = Codec.either(FluidInput.CODEC.codec(), ItemInput.CODEC.codec())
            .xmap(either -> either.map(f -> (Input) f, i -> (Input) i),
                    input -> input instanceof FluidInput f ? Either.left(f) : Either.right((ItemInput) input));

    private static final StreamCodec<RegistryFriendlyByteBuf, Input> INPUT_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public Input decode(RegistryFriendlyByteBuf buf) {
            if (buf.readBoolean()) {
                return new FluidInput(SynthesisRecipes.FLUID_HOLDER_SET_STREAM_CODEC.decode(buf), buf.readVarInt());
            }
            return new ItemInput(Ingredient.CONTENTS_STREAM_CODEC.decode(buf), buf.readVarInt());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, Input input) {
            buf.writeBoolean(input instanceof FluidInput);
            if (input instanceof FluidInput fi) {
                SynthesisRecipes.FLUID_HOLDER_SET_STREAM_CODEC.encode(buf, fi.fluids());
                buf.writeVarInt(fi.amount());
            } else {
                ItemInput ii = (ItemInput) input;
                Ingredient.CONTENTS_STREAM_CODEC.encode(buf, ii.ingredient());
                buf.writeVarInt(ii.count());
            }
        }
    };

    // ========== 产物编解码（{"fluid": ...} 或 {"item": ...}） ==========

    private static final Codec<Fraction> FRACTION_CODEC = Codec.either(
                    SynthesisRecipes.FLUID_STACK_CODEC, SynthesisRecipes.ITEM_STACK_CODEC)
            .xmap(either -> either.map(
                            fs -> Fraction.fluid(fs.getFluid(), fs.getAmount()),
                            is -> Fraction.item(is.getItem(), is.getCount())),
                    frac -> frac.isItem() ? Either.right(frac.toItemStack()) : Either.left(frac.toFluidStack()));

    private static final StreamCodec<RegistryFriendlyByteBuf, Fraction> FRACTION_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public Fraction decode(RegistryFriendlyByteBuf buf) {
            if (buf.readBoolean()) {
                FluidStack fs = FluidStack.STREAM_CODEC.decode(buf);
                return Fraction.fluid(fs.getFluid(), fs.getAmount());
            }
            ItemStack is = ItemStack.STREAM_CODEC.decode(buf);
            return Fraction.item(is.getItem(), is.getCount());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, Fraction fraction) {
            buf.writeBoolean(!fraction.isItem());
            if (fraction.isItem()) {
                ItemStack.STREAM_CODEC.encode(buf, fraction.toItemStack());
            } else {
                FluidStack.STREAM_CODEC.encode(buf, fraction.toFluidStack());
            }
        }
    };

    // ========== 配方编解码 ==========

    public static final MapCodec<DistillationRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            INPUT_CODEC.fieldOf("input").forGetter(DistillationRecipe::input),
            SynthesisRecipes.HEAT_LEVEL_CODEC.optionalFieldOf("heat", BlazeBurnerBlock.HeatLevel.NONE)
                    .forGetter(DistillationRecipe::minHeat),
            FRACTION_CODEC.optionalFieldOf("top", Fraction.none()).forGetter(DistillationRecipe::top),
            FRACTION_CODEC.optionalFieldOf("middle", Fraction.none()).forGetter(DistillationRecipe::middle),
            FRACTION_CODEC.optionalFieldOf("bottom", Fraction.none()).forGetter(DistillationRecipe::bottom),
            Codec.INT.optionalFieldOf("processing_time", 20).forGetter(DistillationRecipe::processingTime)
    ).apply(inst, DistillationRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, DistillationRecipe> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DistillationRecipe decode(RegistryFriendlyByteBuf buf) {
            Input input = INPUT_STREAM_CODEC.decode(buf);
            BlazeBurnerBlock.HeatLevel heat = buf.readEnum(BlazeBurnerBlock.HeatLevel.class);
            Fraction top = readFraction(buf);
            Fraction middle = readFraction(buf);
            Fraction bottom = readFraction(buf);
            int processingTime = buf.readVarInt();
            return new DistillationRecipe(input, heat, top, middle, bottom, processingTime);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, DistillationRecipe recipe) {
            INPUT_STREAM_CODEC.encode(buf, recipe.input);
            buf.writeEnum(recipe.minHeat);
            writeFraction(buf, recipe.top);
            writeFraction(buf, recipe.middle);
            writeFraction(buf, recipe.bottom);
            buf.writeVarInt(recipe.processingTime);
        }

        private Fraction readFraction(RegistryFriendlyByteBuf buf) {
            return buf.readBoolean() ? FRACTION_STREAM_CODEC.decode(buf) : Fraction.none();
        }

        private void writeFraction(RegistryFriendlyByteBuf buf, Fraction fraction) {
            buf.writeBoolean(!fraction.isEmpty());
            if (!fraction.isEmpty()) {
                FRACTION_STREAM_CODEC.encode(buf, fraction);
            }
        }
    };

    // ========== 字段 ==========

    private final Input input;
    private final BlazeBurnerBlock.HeatLevel minHeat;
    private final Fraction top;    // Y+3
    private final Fraction middle; // Y+2
    private final Fraction bottom; // Y+1（物品则进控制器物品输出槽）
    private final int processingTime;

    public DistillationRecipe(Input input, BlazeBurnerBlock.HeatLevel minHeat,
                              Fraction top, Fraction middle, Fraction bottom, int processingTime) {
        this.input = input;
        this.minHeat = minHeat;
        this.top = top;
        this.middle = middle;
        this.bottom = bottom;
        this.processingTime = processingTime;
    }

    // ========== 访问器（机器逻辑与 JEI 使用） ==========

    public Input input() { return input; }
    public BlazeBurnerBlock.HeatLevel minHeat() { return minHeat; }
    public Fraction top() { return top; }
    public Fraction middle() { return middle; }
    public Fraction bottom() { return bottom; }
    public int processingTime() { return processingTime; }

    /** heat=none 表示任意热度均可（包括不加热），与旧 acceptsNoHeat 语义一致 */
    public boolean acceptsNoHeat() { return minHeat == BlazeBurnerBlock.HeatLevel.NONE; }

    /** 检查给定热源是否足够 */
    public boolean heatMatches(BlazeBurnerBlock.HeatLevel current) {
        if (acceptsNoHeat()) return true;
        return current.isAtLeast(minHeat);
    }

    // ========== Recipe 接口 ==========
    // 机器通过 RecipeManager.getAllRecipesFor 遍历匹配（输入是储罐流体/物品槽），
    // 不走原版容器匹配，故 matches/assemble 不使用。

    @Override
    public boolean matches(SingleRecipeInput recipeInput, Level level) { return false; }

    @Override
    public ItemStack assemble(SingleRecipeInput recipeInput, HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return true; }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public RecipeSerializer<?> getSerializer() { return SynthesisRecipes.DISTILLATION_SERIALIZER.get(); }

    @Override
    public RecipeType<?> getType() { return SynthesisRecipes.DISTILLATION_TYPE.get(); }

    // ========== 序列化器 ==========

    public static class Serializer implements RecipeSerializer<DistillationRecipe> {
        @Override
        public MapCodec<DistillationRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, DistillationRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
