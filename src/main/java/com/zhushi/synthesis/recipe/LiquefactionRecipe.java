package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 液化配方 — 数据包 JSON 驱动（{@code synthesis:liquefaction}）。
 *
 * <p>JSON 示例：
 * <pre>{@code
 * {
 *   "type": "synthesis:liquefaction",
 *   "input":  { "fluid": "synthesis:petroleum_gas", "amount": 50 },
 *   "output": { "fluid": "synthesis:liquefied_petroleum_gas", "amount": 5 },
 *   "processing_time": 20
 * }
 * }</pre>
 *
 * @param input          输入流体（气体，顶层进入）
 * @param output         输出流体（液化产物，底层输出）
 * @param processingTime 处理时间（tick）
 */
public record LiquefactionRecipe(
        FluidStack input,
        FluidStack output,
        int processingTime
) implements Recipe<SingleRecipeInput> {

    public static final MapCodec<LiquefactionRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            SynthesisRecipes.FLUID_STACK_CODEC.fieldOf("input").forGetter(LiquefactionRecipe::input),
            SynthesisRecipes.FLUID_STACK_CODEC.fieldOf("output").forGetter(LiquefactionRecipe::output),
            Codec.INT.optionalFieldOf("processing_time", 20).forGetter(LiquefactionRecipe::processingTime)
    ).apply(inst, LiquefactionRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, LiquefactionRecipe> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LiquefactionRecipe decode(RegistryFriendlyByteBuf buf) {
            FluidStack input = FluidStack.STREAM_CODEC.decode(buf);
            FluidStack output = FluidStack.STREAM_CODEC.decode(buf);
            int processingTime = buf.readVarInt();
            return new LiquefactionRecipe(input, output, processingTime);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, LiquefactionRecipe recipe) {
            FluidStack.STREAM_CODEC.encode(buf, recipe.input);
            FluidStack.STREAM_CODEC.encode(buf, recipe.output);
            buf.writeVarInt(recipe.processingTime);
        }
    };

    // ========== Recipe 接口 ==========
    // 液化器通过 RecipeManager.getAllRecipesFor 遍历匹配，不走原版容器匹配。

    @Override
    public boolean matches(SingleRecipeInput recipeInput, Level level) { return false; }

    @Override
    public ItemStack assemble(SingleRecipeInput recipeInput, HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return true; }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public RecipeSerializer<?> getSerializer() { return SynthesisRecipes.LIQUEFACTION_SERIALIZER.get(); }

    @Override
    public RecipeType<?> getType() { return SynthesisRecipes.LIQUEFACTION_TYPE.get(); }

    // ========== 序列化器 ==========

    public static class Serializer implements RecipeSerializer<LiquefactionRecipe> {
        @Override
        public MapCodec<LiquefactionRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, LiquefactionRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
