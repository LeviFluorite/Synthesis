package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

/**
 * 风扇漂白配方 — 物品在漂白液气流的空气流中穿过被漂白。
 *
 * <p>JSON 形式（与 Create 的加工配方风格保持一致）：</p>
 * <pre>
 * {
 *   "type": "synthesis:bleaching",
 *   "ingredient": { "tag": "minecraft:wool" },
 *   "result": { "id": "minecraft:white_wool" },
 *   "processing_time": 100
 * }
 * </pre>
 *
 * <p>机器端：由 {@code BleachingFanType}（Create 风扇处理类型）在风扇气流中调用。
 * 配方数据包驱动，/reload 可热重载。</p>
 */
public class BleachingRecipe implements Recipe<SingleRecipeInput> {

    protected final Ingredient ingredient;
    protected final ItemStack result;
    protected final int processingTime;

    public BleachingRecipe(Ingredient ingredient, ItemStack result, int processingTime) {
        this.ingredient = ingredient;
        this.result = result;
        this.processingTime = processingTime;
    }

    public Ingredient ingredient() {
        return ingredient;
    }

    public ItemStack result() {
        return result;
    }

    public int processingTime() {
        return processingTime;
    }

    @Override
    public boolean matches(SingleRecipeInput input, Level level) {
        return !input.item().isEmpty() && ingredient.test(input.item());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput input, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    // ===== 供 Create 风扇处理流程显示/计时使用 =====

    public int getProcessingDuration() {
        return processingTime;
    }

    // ========== 原版 Recipe 空实现（本配方不进任何机器格子） ==========

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SynthesisRecipes.BLEACHING_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return SynthesisRecipes.BLEACHING_TYPE.get();
    }

    // ========== 序列化 ==========

    public static class Serializer implements RecipeSerializer<BleachingRecipe> {

        public static final MapCodec<BleachingRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                Ingredient.CODEC.fieldOf("ingredient").forGetter(r -> r.ingredient),
                SynthesisRecipes.RESULT_ITEM_CODEC.fieldOf("result").forGetter(r -> r.result),
                Codec.INT.optionalFieldOf("processing_time", 100).forGetter(r -> r.processingTime)
        ).apply(inst, BleachingRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, BleachingRecipe> STREAM_CODEC = StreamCodec.composite(
                Ingredient.CONTENTS_STREAM_CODEC, BleachingRecipe::ingredient,
                ItemStack.STREAM_CODEC, BleachingRecipe::result,
                ByteBufCodecs.VAR_INT, BleachingRecipe::processingTime,
                BleachingRecipe::new);

        @Override
        public MapCodec<BleachingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, BleachingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
