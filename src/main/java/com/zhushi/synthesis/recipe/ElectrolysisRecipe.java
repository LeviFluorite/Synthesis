package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 电解配方 — 数据包 JSON 驱动（{@code synthesis:electrolysis}）。
 *
 * <p>JSON 示例（氯碱）：
 * <pre>{@code
 * {
 *   "type": "synthesis:electrolysis",
 *   "input": { "fluid": "synthesis:brine", "amount": 500 },
 *   "output_fluids": [
 *     { "fluid": "synthesis:chlorine", "amount": 250 },
 *     { "fluid": "synthesis:naoh_solution", "amount": 250 }
 *   ],
 *   "processing_time": 200
 * }
 * }</pre>
 *
 * 输入为单一流体，产物为 1~2 种流体（对应电解槽的 2 个产物槽），速度由电解器转速决定。
 */
public class ElectrolysisRecipe implements Recipe<SingleRecipeInput> {

    /** 电解槽只有 2 个产物槽 */
    public static final int MAX_OUTPUTS = 2;

    private static final Codec<List<FluidStack>> OUTPUTS_CODEC = SynthesisRecipes.FLUID_STACK_CODEC.listOf()
            .flatXmap(list -> list.size() <= MAX_OUTPUTS
                            ? DataResult.success(List.copyOf(list))
                            : DataResult.error(() -> "synthesis:electrolysis supports at most "
                                    + MAX_OUTPUTS + " output fluids (got " + list.size() + ")"),
                    DataResult::success);

    public static final MapCodec<ElectrolysisRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            SynthesisRecipes.FLUID_STACK_CODEC.fieldOf("input").forGetter(ElectrolysisRecipe::input),
            OUTPUTS_CODEC.fieldOf("output_fluids").forGetter(ElectrolysisRecipe::outputFluids),
            Codec.INT.optionalFieldOf("processing_time", 200).forGetter(ElectrolysisRecipe::processingTime)
    ).apply(inst, ElectrolysisRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ElectrolysisRecipe> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ElectrolysisRecipe decode(RegistryFriendlyByteBuf buf) {
            FluidStack input = FluidStack.STREAM_CODEC.decode(buf);
            List<FluidStack> outputs = FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
            int processingTime = buf.readVarInt();
            return new ElectrolysisRecipe(input, outputs, processingTime);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ElectrolysisRecipe recipe) {
            FluidStack.STREAM_CODEC.encode(buf, recipe.input);
            FluidStack.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, recipe.outputFluids);
            buf.writeVarInt(recipe.processingTime);
        }
    };

    private final FluidStack input;
    private final List<FluidStack> outputFluids;
    private final int processingTime;

    public ElectrolysisRecipe(FluidStack input, List<FluidStack> outputFluids, int processingTime) {
        this.input = input;
        this.outputFluids = outputFluids;
        this.processingTime = processingTime;
    }

    public FluidStack input() { return input; }
    public List<FluidStack> outputFluids() { return outputFluids; }
    public int processingTime() { return processingTime; }

    // ========== Recipe 接口 ==========
    // 电解器通过 RecipeManager.getAllRecipesFor 遍历匹配（输入来自电解槽储罐），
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
    public RecipeSerializer<?> getSerializer() { return SynthesisRecipes.ELECTROLYSIS_SERIALIZER.get(); }

    @Override
    public RecipeType<?> getType() { return SynthesisRecipes.ELECTROLYSIS_TYPE.get(); }

    // ========== 序列化器 ==========

    public static class Serializer implements RecipeSerializer<ElectrolysisRecipe> {
        @Override
        public MapCodec<ElectrolysisRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ElectrolysisRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
