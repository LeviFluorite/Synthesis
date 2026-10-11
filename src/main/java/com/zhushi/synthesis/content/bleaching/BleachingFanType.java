package com.zhushi.synthesis.content.bleaching;

import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.foundation.recipe.RecipeApplier;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.SynthesisMod;
import com.zhushi.synthesis.mixin.FanProcessingTypeRegistryAccessor;
import com.zhushi.synthesis.recipe.BleachingRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * 「漂白」风扇处理类型 —— 鼓风机的气流穿过漂白液时变为漂白气流，
 * 气流中的物品按 {@link BleachingRecipe} 数据包配方漂白
 * （羊毛/床/蜡烛/陶瓦/地毯/潜影盒 → 白色版本，整合包可自由增改配方）。
 *
 * <p>注册进 Create 的 {@code CreateBuiltInRegistries.FAN_PROCESSING_TYPE}，
 * 与官方的洗涤（水）/烟熏（火）/魂灼（魂火）同一机制，无需修改 Create。</p>
 */
public class BleachingFanType implements FanProcessingType {

    /** 气流粒子着色：漂白液的平均色（淡黄绿白） */
    private static final int AIR_COLOR = 0xE9F2E2;

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final BleachingFanType INSTANCE = new BleachingFanType();

    /**
     * 把本类型注入 Create 的风扇处理体系。
     *
     * <p><b>为什么不在构造函数里 Registry.register？</b>
     * 实测（2026-10-11）：Create 的 {@code FAN_PROCESSING_TYPE} 内建注册表在 mod
     * 构造阶段就已冻结（ Forgified Fabric API 的注册表同步会提前冻结），构造函数和
     * common setup 的直接注册都会抛 "Registry is already frozen"。Create 自带类型是
     * 在 bootstrap 期类加载时注册的，addon 没有那个时机。</p>
     *
     * <p>因此这里在 common setup（一切冻结完成后）做两件事，均失败安全：</p>
     * <ol>
     *   <li>反射临时解冻注册表补注册（供 API 按 id 查询；失败不影响功能）；</li>
     *   <li>通过 Accessor Mixin 把类型插入 {@code FanProcessingTypeRegistry.SORTED_TYPES}
     *       —— 这是 {@code getAt()} 实际遍历的列表，风扇生效的真正开关。</li>
     * </ol>
     */
    public static void registerIntoCreate() {
        // ① 注册表补注册（反射临时解冻，注册完恢复冻结状态）
        try {
            net.minecraft.core.Registry<FanProcessingType> registry = CreateBuiltInRegistries.FAN_PROCESSING_TYPE;
            if (registry.get(ID) == null) {
                if (!(registry instanceof net.minecraft.core.MappedRegistry<?> mapped)) {
                    throw new IllegalStateException("FAN_PROCESSING_TYPE 不是 MappedRegistry: " + registry.getClass());
                }
                java.lang.reflect.Field frozenField = net.minecraft.core.MappedRegistry.class.getDeclaredField("frozen");
                frozenField.setAccessible(true);
                boolean wasFrozen = frozenField.getBoolean(mapped);
                frozenField.setBoolean(mapped, false);
                try {
                    net.minecraft.core.Registry.register(registry, ID, INSTANCE);
                } finally {
                    frozenField.setBoolean(mapped, wasFrozen);
                }
            }
            LOGGER.info("漂白风扇类型已补注册进 Create 注册表");
        } catch (Throwable t) {
            LOGGER.warn("漂白风扇类型注册表补注册失败（不影响风扇漂白功能）", t);
        }

        // ② 注入排序列表（getAt() 实际遍历的列表 —— 功能生效的真正开关）
        try {
            List<FanProcessingType> sorted = FanProcessingTypeRegistryAccessor.getSortedTypes();
            if (!sorted.contains(INSTANCE)) {
                sorted.add(INSTANCE);
                sorted.sort(java.util.Comparator.comparingInt(FanProcessingType::getPriority));
            }
            LOGGER.info("漂白风扇类型已加入风扇处理排序表（当前 {} 种类型）", sorted.size());
        } catch (Throwable t) {
            LOGGER.error("漂白风扇类型注入排序表失败 —— 风扇漂白功能不可用！", t);
        }
    }

    private static final net.minecraft.resources.ResourceLocation ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "bleaching");

    @Override
    public boolean isValidAt(Level level, BlockPos pos) {
        FluidState fluidState = level.getFluidState(pos);
        return !fluidState.isEmpty() && fluidState.getType().isSame(SynthesisFluids.BLEACH.get());
    }

    @Override
    public int getPriority() {
        // 与其它液体类型不会同时命中（一格只能装一种流体），优先级只需保证确定性的排序
        return 1000;
    }

    @Override
    public boolean canProcess(ItemStack stack, Level level) {
        return findRecipe(stack, level).isPresent();
    }

    @Override
    public List<ItemStack> process(ItemStack stack, Level level) {
        Optional<RecipeHolder<BleachingRecipe>> recipe = findRecipe(stack, level);
        if (recipe.isEmpty()) {
            return List.of();
        }
        // 复用 Create 的产物应用工具：正确处理概率产物与带容器的物品
        return RecipeApplier.applyRecipeOn(level, stack, recipe.get().value(), true);
    }

    @Override
    public void spawnProcessingParticles(Level level, Vec3 location) {
        RandomSource random = level.random;
        for (int i = 0; i < 4; i++) {
            level.addParticle(ParticleTypes.CLOUD,
                    location.x + (random.nextDouble() - 0.5) * 0.6,
                    location.y + random.nextDouble() * 0.4,
                    location.z + (random.nextDouble() - 0.5) * 0.6,
                    0, 0.02, 0);
        }
        if (random.nextFloat() < 0.4f) {
            level.addParticle(ParticleTypes.BUBBLE,
                    location.x + (random.nextDouble() - 0.5) * 0.5,
                    location.y + random.nextDouble() * 0.3,
                    location.z + (random.nextDouble() - 0.5) * 0.5,
                    0, 0.04, 0);
        }
    }

    @Override
    public void morphAirFlow(FanProcessingType.AirFlowParticleAccess access, RandomSource random) {
        access.setColor(AIR_COLOR);
        access.setAlpha(0.85f);
        if (random.nextFloat() < 0.25f) {
            access.spawnExtraParticle(ParticleTypes.BUBBLE, 0.5f);
        }
    }

    @Override
    public void affectEntity(Entity entity, Level level) {
        // 漂白气流对生物无作用（不会像洗涤那样灭火）——刻意保守
    }

    private static Optional<RecipeHolder<BleachingRecipe>> findRecipe(ItemStack stack, Level level) {
        return level.getRecipeManager()
                .getAllRecipesFor(SynthesisRecipes.BLEACHING_TYPE.get())
                .stream()
                .filter(holder -> holder.value().matches(new SingleRecipeInput(stack), level))
                .findFirst();
    }
}
