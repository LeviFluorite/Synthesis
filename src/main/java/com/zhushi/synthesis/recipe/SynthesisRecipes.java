package com.zhushi.synthesis.recipe;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 合成模组的配方类型注册中心（原版 Recipe 体系）。
 * <p>
 * 分馏 / 液化 / 反应器 / 电解四种自定义配方均为数据包 JSON 驱动：
 * 可通过 /reload 热重载，整合包与数据包作者可自由增改。
 * 机器 BlockEntity 与 JEI 插件统一从 RecipeManager 读取。
 */
public class SynthesisRecipes {

    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, SynthesisMod.MOD_ID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, SynthesisMod.MOD_ID);

    // ========== 分馏 ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<DistillationRecipe>> DISTILLATION_TYPE =
            RECIPE_TYPES.register("distillation", () -> RecipeType.simple(id("distillation")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DistillationRecipe>> DISTILLATION_SERIALIZER =
            RECIPE_SERIALIZERS.register("distillation", DistillationRecipe.Serializer::new);

    // ========== 液化 ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<LiquefactionRecipe>> LIQUEFACTION_TYPE =
            RECIPE_TYPES.register("liquefaction", () -> RecipeType.simple(id("liquefaction")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LiquefactionRecipe>> LIQUEFACTION_SERIALIZER =
            RECIPE_SERIALIZERS.register("liquefaction", LiquefactionRecipe.Serializer::new);

    // ========== 液化分层分离（液化精馏柱用） ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<LiquefactionFractionRecipe>> LIQUEFACTION_FRACTION_TYPE =
            RECIPE_TYPES.register("liquefaction_fraction", () -> RecipeType.simple(id("liquefaction_fraction")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<LiquefactionFractionRecipe>> LIQUEFACTION_FRACTION_SERIALIZER =
            RECIPE_SERIALIZERS.register("liquefaction_fraction", LiquefactionFractionRecipe.Serializer::new);

    // ========== 反应器 ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<ReactorRecipe>> REACTOR_TYPE =
            RECIPE_TYPES.register("reactor", () -> RecipeType.simple(id("reactor")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ReactorRecipe>> REACTOR_SERIALIZER =
            RECIPE_SERIALIZERS.register("reactor", ReactorRecipe.Serializer::new);

    // ========== 电解 ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<ElectrolysisRecipe>> ELECTROLYSIS_TYPE =
            RECIPE_TYPES.register("electrolysis", () -> RecipeType.simple(id("electrolysis")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ElectrolysisRecipe>> ELECTROLYSIS_SERIALIZER =
            RECIPE_SERIALIZERS.register("electrolysis", ElectrolysisRecipe.Serializer::new);

    // ========== 风扇漂白 ==========
    public static final DeferredHolder<RecipeType<?>, RecipeType<BleachingRecipe>> BLEACHING_TYPE =
            RECIPE_TYPES.register("bleaching", () -> RecipeType.simple(id("bleaching")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<BleachingRecipe>> BLEACHING_SERIALIZER =
            RECIPE_SERIALIZERS.register("bleaching", BleachingRecipe.Serializer::new);

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, path);
    }

    // ========== 通用编解码工具 ==========

    /** 流体堆 JSON：{"fluid": "synthesis:xxx", "amount": 100}（amount 可省，默认 1000） */
    public static final Codec<FluidStack> FLUID_STACK_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            BuiltInRegistries.FLUID.holderByNameCodec().fieldOf("fluid")
                    .forGetter(fs -> fs.getFluid().builtInRegistryHolder()),
            Codec.INT.optionalFieldOf("amount", 1000).forGetter(FluidStack::getAmount)
    ).apply(inst, FluidStack::new));

    /** 物品堆 JSON：{"item": "synthesis:xxx", "count": 1}（count 可省，默认 1） */
    public static final Codec<ItemStack> ITEM_STACK_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("item").forGetter(ItemStack::getItemHolder),
            Codec.INT.optionalFieldOf("count", 1).forGetter(ItemStack::getCount)
    ).apply(inst, ItemStack::new));

    /** Create 风格产物 JSON：{"id": "synthesis:xxx", "count": 1}（count 可省，默认 1） */
    public static final Codec<ItemStack> RESULT_ITEM_CODEC = RecordCodecBuilder.create(inst -> inst.group(
            BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("id").forGetter(ItemStack::getItemHolder),
            Codec.INT.optionalFieldOf("count", 1).forGetter(ItemStack::getCount)
    ).apply(inst, ItemStack::new));

    /** 热度等级 JSON："none" / "kindled" / "seething"（none = 任意热度，包括不加热） */
    public static final Codec<BlazeBurnerBlock.HeatLevel> HEAT_LEVEL_CODEC = Codec.STRING.xmap(
            s -> switch (s.toLowerCase(Locale.ROOT)) {
                case "kindled" -> BlazeBurnerBlock.HeatLevel.KINDLED;
                case "seething" -> BlazeBurnerBlock.HeatLevel.SEETHING;
                default -> BlazeBurnerBlock.HeatLevel.NONE;
            },
            heat -> heat.name().toLowerCase(Locale.ROOT));

    /** HolderSet&lt;Fluid&gt; JSON："synthesis:xxx"、"#c:tag" 或 ["a", "b"] 三种形式 */
    public static final Codec<HolderSet<Fluid>> FLUID_HOLDER_SET_CODEC =
            Codec.either(Codec.STRING, Codec.STRING.listOf()).flatXmap(
                    either -> {
                        List<String> ids = either.map(List::of, java.util.function.Function.identity());
                        if (ids.size() == 1 && ids.get(0).startsWith("#")) {
                            TagKey<Fluid> key = TagKey.create(Registries.FLUID,
                                    ResourceLocation.parse(ids.get(0).substring(1)));
                            return DataResult.success((HolderSet<Fluid>) BuiltInRegistries.FLUID.getOrCreateTag(key));
                        }
                        List<Holder<Fluid>> holders = new ArrayList<>();
                        for (String id : ids) {
                            Optional<Holder.Reference<Fluid>> holder;
                            try {
                                holder = BuiltInRegistries.FLUID.getHolder(ResourceLocation.parse(id));
                            } catch (Exception e) {
                                return DataResult.error(() -> "Invalid fluid id in recipe: " + id);
                            }
                            if (holder.isEmpty()) {
                                return DataResult.error(() -> "Unknown fluid in recipe: " + id);
                            }
                            holders.add(holder.get());
                        }
                        return DataResult.success((HolderSet<Fluid>) HolderSet.direct(holders));
                    },
                    set -> {
                        Optional<TagKey<Fluid>> key = set.unwrapKey();
                        if (key.isPresent()) {
                            return DataResult.success(Either.<String, List<String>>left("#" + key.get().location()));
                        }
                        List<String> ids = set.stream()
                                .map(h -> h.unwrapKey().orElseThrow().location().toString())
                                .toList();
                        return DataResult.success(Either.<String, List<String>>right(ids));
                    });

    /** HolderSet&lt;Fluid&gt; 网络编码：标签传 TagKey（客户端解析），直接集合传成员列表 */
    public static final StreamCodec<RegistryFriendlyByteBuf, HolderSet<Fluid>> FLUID_HOLDER_SET_STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public HolderSet<Fluid> decode(RegistryFriendlyByteBuf buf) {
                    if (buf.readBoolean()) {
                        TagKey<Fluid> key = TagKey.create(Registries.FLUID, buf.readResourceLocation());
                        return BuiltInRegistries.FLUID.getTag(key)
                                .map(named -> (HolderSet<Fluid>) named)
                                .orElse(HolderSet.empty());
                    }
                    int size = buf.readVarInt();
                    List<Holder<Fluid>> holders = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        holders.add(BuiltInRegistries.FLUID.getHolder(buf.readResourceLocation()).orElseThrow());
                    }
                    return HolderSet.direct(holders);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, HolderSet<Fluid> set) {
                    Optional<TagKey<Fluid>> key = set.unwrapKey();
                    buf.writeBoolean(key.isPresent());
                    if (key.isPresent()) {
                        buf.writeResourceLocation(key.get().location());
                        return;
                    }
                    List<Holder<Fluid>> holders = set.stream().toList();
                    buf.writeVarInt(holders.size());
                    for (Holder<Fluid> holder : holders) {
                        buf.writeResourceLocation(holder.unwrapKey().orElseThrow().location());
                    }
                }
            };

    private SynthesisRecipes() {}
}
