package com.zhushi.synthesis.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 液化分层分离配方 — 数据包 JSON 驱动（{@code synthesis:liquefaction_fraction}）。
 *
 * <p>用于液化精馏柱（多层储罐塔）：一股混合气体从塔顶进入，逐层向下流动，
 * <b>只在配方列出的层冷凝出指定液体</b>，未列出的层不冷凝（气体原样穿过）。
 *
 * <p>JSON 示例：
 * <pre>{@code
 * {
 *   "type": "synthesis:liquefaction_fraction",
 *   "input":  { "fluid": "synthesis:petroleum_gas", "amount": 100 },
 *   "layers": [
 *     { "layer": 1, "fluid": "synthesis:liquefied_mixed_c4", "amount": 20 },
 *     { "layer": 2, "fluid": "synthesis:liquefied_mixed_c3", "amount": 30 }
 *   ],
 *   "processing_time": 10
 * }
 * }</pre>
 *
 * <p><b>层索引约定（与 {@code LiquefierData} 的层罐下标完全一致，务必勿改）</b>：
 * <ul>
 *   <li>内部层索引 {@code layerIndex}：<b>0 = 最底层</b>（controller 所在 Y），
 *       {@code height - 1} = 顶层（进气层）；</li>
 *   <li>JSON 的 {@code layer} 是<b>从下往上数的人类可读层号</b>：
 *       {@code layer = 1} 表示从下往上第 1 层（即 {@code layerIndex = 0}），
 *       恒有 {@code layerIndex = layer - 1}；</li>
 *   <li>按精馏常识：<b>高沸点组分在更靠下的层冷凝</b>（塔底温度高），
 *       所以重/高沸点组分给更小的 layer 号，轻/低沸点组分给更大的 layer 号。
 *       例：空气分离 → 液氧（沸点高）给 layer 4，液氮（沸点低）给 layer 6。</li>
 * </ul>
 *
 * <p><b>格式约束</b>：同一条配方必须带 <b>2–6 个</b> layer 产物；层号范围 1..8
 * （液化精馏柱塔高上限 8）；同一层不能出现两次。违反约束的数据包配方会在加载时报错，
 * 而不是静默丢层。
 *
 * <p>产量口径沿用现有液化配方：进气:产物 ≈ 10:1（参考 {@code air 10 → 1}、{@code 50 → 5}）。
 *
 * @param input          输入混合气体（顶层进入）
 * @param layers         各层产物（已按层号从大到小排好 = JEI 里从上到下）
 * @param processingTime 处理时间（tick）
 */
public record LiquefactionFractionRecipe(
        FluidStack input,
        List<LayerOutput> layers,
        int processingTime
) implements Recipe<SingleRecipeInput> {

    /** 层号下限（JSON 口径：1 = 从下往上第 1 层） */
    public static final int MIN_LAYER = 1;
    /** 层号上限（= {@code LiquefierData.MAX_HEIGHT} 塔高上限 8） */
    public static final int MAX_LAYER = 8;
    /** 单条配方最少层数 */
    public static final int MIN_LAYERS = 2;
    /** 单条配方最多层数 */
    public static final int MAX_LAYERS = 6;
    /** 默认处理时间（tick） */
    public static final int DEFAULT_PROCESSING_TIME = 10;

    // ========== 单层产物 ==========

    /**
     * 单层产物：{@code layer} = 从下往上第几层（1 = 最底层），{@code output} = 该层冷凝出的液体。
     *
     * <p>注意 JSON 是扁平结构（{@code layer}/{@code fluid}/{@code amount} 同一层），
     * 而 {@link SynthesisRecipes#FLUID_STACK_CODEC} 是整对象 Codec、无法拆进同一个 group，
     * 所以这里按同样的 {"fluid","amount"} 口径内联两个字段（amount 默认 1000，与
     * {@code FLUID_STACK_CODEC} 保持一致）。
     */
    public record LayerOutput(int layer, FluidStack output) {
        public static final Codec<LayerOutput> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.INT.fieldOf("layer").forGetter(LayerOutput::layer),
                BuiltInRegistries.FLUID.holderByNameCodec().fieldOf("fluid")
                        .forGetter(lo -> lo.output().getFluid().builtInRegistryHolder()),
                Codec.INT.optionalFieldOf("amount", 1000).forGetter(lo -> lo.output().getAmount())
        ).apply(inst, (layer, fluid, amount) -> new LayerOutput(layer, new FluidStack(fluid, amount))));

        public static final StreamCodec<RegistryFriendlyByteBuf, LayerOutput> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public LayerOutput decode(RegistryFriendlyByteBuf buf) {
                        int layer = buf.readVarInt();
                        FluidStack output = FluidStack.STREAM_CODEC.decode(buf);
                        return new LayerOutput(layer, output);
                    }

                    @Override
                    public void encode(RegistryFriendlyByteBuf buf, LayerOutput value) {
                        buf.writeVarInt(value.layer());
                        FluidStack.STREAM_CODEC.encode(buf, value.output());
                    }
                };
    }

    // ========== 配方编解码 ==========

    /** 校验并规范化层列表：2–6 层、层号 1..8、同层不重复、产物必须非空且数量 > 0。 */
    private static DataResult<List<LayerOutput>> validateLayers(List<LayerOutput> list) {
        if (list.size() < MIN_LAYERS || list.size() > MAX_LAYERS) {
            return DataResult.error(() -> "liquefaction_fraction: layers 数量必须为 "
                    + MIN_LAYERS + ".." + MAX_LAYERS + "，实际 " + list.size());
        }
        Set<Integer> seen = new HashSet<>();
        for (LayerOutput entry : list) {
            if (entry.layer() < MIN_LAYER || entry.layer() > MAX_LAYER) {
                return DataResult.error(() -> "liquefaction_fraction: layer 必须在 "
                        + MIN_LAYER + ".." + MAX_LAYER + "（塔高上限 8），实际 " + entry.layer());
            }
            if (entry.output() == null || entry.output().isEmpty()) {
                return DataResult.error(() -> "liquefaction_fraction: 第 " + entry.layer() + " 层产物为空或 amount <= 0");
            }
            if (!seen.add(entry.layer())) {
                return DataResult.error(() -> "liquefaction_fraction: 第 " + entry.layer() + " 层重复出现");
            }
        }
        return DataResult.success(list);
    }

    /** layers 编解码：先按约束校验，再交给 record 构造器排序。 */
    private static final Codec<List<LayerOutput>> LAYERS_CODEC =
            Codec.list(LayerOutput.CODEC).flatXmap(
                    LiquefactionFractionRecipe::validateLayers,
                    list -> DataResult.success(list));

    public static final MapCodec<LiquefactionFractionRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            SynthesisRecipes.FLUID_STACK_CODEC.fieldOf("input").forGetter(LiquefactionFractionRecipe::input),
            LAYERS_CODEC.fieldOf("layers").forGetter(LiquefactionFractionRecipe::layers),
            Codec.INT.optionalFieldOf("processing_time", DEFAULT_PROCESSING_TIME)
                    .forGetter(LiquefactionFractionRecipe::processingTime)
    ).apply(inst, LiquefactionFractionRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, LiquefactionFractionRecipe> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public LiquefactionFractionRecipe decode(RegistryFriendlyByteBuf buf) {
                    FluidStack input = FluidStack.STREAM_CODEC.decode(buf);
                    int size = buf.readVarInt();
                    List<LayerOutput> layers = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        layers.add(LayerOutput.STREAM_CODEC.decode(buf));
                    }
                    int processingTime = buf.readVarInt();
                    return new LiquefactionFractionRecipe(input, layers, processingTime);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, LiquefactionFractionRecipe recipe) {
                    FluidStack.STREAM_CODEC.encode(buf, recipe.input);
                    buf.writeVarInt(recipe.layers.size());
                    for (LayerOutput layer : recipe.layers) {
                        LayerOutput.STREAM_CODEC.encode(buf, layer);
                    }
                    buf.writeVarInt(recipe.processingTime);
                }
            };

    /** 规范化：拷贝 + 按层号从大到小排序（JEI 里即「从上到下」；机器侧顺序无关）。 */
    public LiquefactionFractionRecipe {
        layers = (layers == null ? List.<LayerOutput>of() : layers).stream()
                .sorted(Comparator.comparingInt(LayerOutput::layer).reversed())
                .toList();
    }

    // ========== 查询（机器逻辑与 JEI 共用） ==========

    /** 该输入流体是否能套用本配方（种类一致且数量足够）。 */
    public boolean matches(FluidStack stack) {
        return !stack.isEmpty()
                && stack.getAmount() >= input.getAmount()
                && FluidStack.isSameFluidSameComponents(stack, input);
    }

    /**
     * 某层应冷凝出的液体。
     *
     * @param layerIndex 内部层索引：<b>0 = 最底层</b>，{@code height-1} = 顶层
     * @return 该层产物；未列出的层返回 {@link FluidStack#EMPTY}（表示不冷凝、气体穿过）
     */
    public FluidStack outputForLayer(int layerIndex) {
        int jsonLayer = layerIndex + 1;
        for (LayerOutput entry : layers) {
            if (entry.layer() == jsonLayer) return entry.output();
        }
        return FluidStack.EMPTY;
    }

    /** 某层是否有产物（未列出的层 = false，不冷凝）。 */
    public boolean hasOutputAtLayer(int layerIndex) {
        return !outputForLayer(layerIndex).isEmpty();
    }

    /** 配方里最高层号（JSON 口径，1..8）；用于 JEI 画塔。 */
    public int maxLayer() {
        int max = 0;
        for (LayerOutput entry : layers) {
            max = Math.max(max, entry.layer());
        }
        return max;
    }

    /** 进气量（mB）。 */
    public int inputAmount() {
        return input.getAmount();
    }

    // ========== Recipe 接口 ==========
    // 精馏柱通过 RecipeManager.getAllRecipesFor 遍历匹配，不走原版容器匹配。

    @Override
    public boolean matches(SingleRecipeInput recipeInput, Level level) { return false; }

    @Override
    public ItemStack assemble(SingleRecipeInput recipeInput, HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return true; }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) { return ItemStack.EMPTY; }

    @Override
    public RecipeSerializer<?> getSerializer() { return SynthesisRecipes.LIQUEFACTION_FRACTION_SERIALIZER.get(); }

    @Override
    public RecipeType<?> getType() { return SynthesisRecipes.LIQUEFACTION_FRACTION_TYPE.get(); }

    // ========== 序列化器 ==========

    public static class Serializer implements RecipeSerializer<LiquefactionFractionRecipe> {
        @Override
        public MapCodec<LiquefactionFractionRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, LiquefactionFractionRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
