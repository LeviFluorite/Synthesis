package com.zhushi.synthesis.content.bleaching;

import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.foundation.recipe.RecipeApplier;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.recipe.BleachingRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
