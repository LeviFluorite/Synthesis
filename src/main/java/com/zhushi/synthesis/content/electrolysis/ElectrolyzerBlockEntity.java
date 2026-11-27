package com.zhushi.synthesis.content.electrolysis;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisConfig;
import com.zhushi.synthesis.recipe.ElectrolysisRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 电解器方块实体 — Create 动能方块，成对驱动正下方的电解槽。
 *
 * <p>布局（与"搅拌器在上、盆在下"的原版 Create 搭配一致）：
 * <pre>
 *   [电解器]  ← 传动轴接入 RPM
 *   [电解槽]  ← 电解液输入 + 2 个产物槽
 * </pre>
 * 处理速度随转速提升（每 16 RPM 一档，至少 1 档）；不消耗热源（电力驱动）。
 */
public class ElectrolyzerBlockEntity extends KineticBlockEntity {

    private static final int SYNC_RATE = 8;
    private static final String SPACING = "    ";

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public int processingDuration = -1;

    @Nullable
    private ElectrolysisRecipe currentRecipe = null;
    private int syncCooldown = 0;

    public ElectrolyzerBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.ELECTROLYZER.get(), pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

    @Override
    public float calculateStressApplied() {
        return SynthesisConfig.ELECTROLYSIS_STRESS.get().floatValue();
    }

    // ========== 电解槽配对（下方隔一格空气，类似搅拌器悬在盆上方） ==========

    /** 电解器与电解槽之间必须空一格（该格为放电区） */
    public static final int CELL_GAP = 1;

    @Nullable
    private ElectrolysisCellBlockEntity getCell() {
        if (level == null) return null;
        BlockEntity be = level.getBlockEntity(worldPosition.below(CELL_GAP + 1));
        return be instanceof ElectrolysisCellBlockEntity cell ? cell : null;
    }

    // ========== 刻处理 ==========

    @Override
    public void tick() {
        super.tick();
        if (!hasLevel()) return;

        updateRunningState();
        if (level.isClientSide) return;

        if (syncCooldown > 0) syncCooldown--;

        ElectrolysisCellBlockEntity cell = getCell();
        if (cell == null || getSpeed() == 0) {
            if (processingTime > 0) resetProcessing();
            return;
        }

        if (processingTime < 0) {
            tryStartProcessing(cell);
        }

        if (processingTime > 0 && isValid(cell, currentRecipe)) {
            processingTime--;
            progress = 1f - (float) processingTime / processingDuration;
            spawnDischargeEffects(processingTime);
            if (processingTime <= 0) {
                completeProcessing(cell);
            }
        } else if (processingTime >= 0 && !isValid(cell, currentRecipe)) {
            resetProcessing();
        }

        if (syncCooldown == 0) {
            sendData();
            syncCooldown = SYNC_RATE;
        }
    }

    // ========== 雷电特效（仅限电解槽及上方） ==========

    /** 处理中：放电格内持续电弧火花，周期性闪光 */
    private void spawnDischargeEffects(int remainingTicks) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        double x = worldPosition.getX() + 0.5;
        double y = worldPosition.getY() - 1.0;   // 电解槽与电解器之间的空气格
        double z = worldPosition.getZ() + 0.5;

        serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 0.2, z,
                3, 0.32, 0.35, 0.32, 0.02);

        if (remainingTicks % 40 == 0) {
            serverLevel.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 2, 0.1, 0.2, 0.1, 0.0);
            serverLevel.playSound(null, worldPosition, SoundEvents.LIGHTNING_BOLT_IMPACT,
                    SoundSource.BLOCKS, 0.25f, 1.6f);
        }
    }

    /** 批次完成：仅视觉闪电（不造成伤害/不引燃），可用配置关闭 */
    private void spawnCompletionLightning() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!SynthesisConfig.ELECTROLYSIS_LIGHTNING.get()) return;
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(serverLevel);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(worldPosition.below()));
        bolt.setVisualOnly(true);
        bolt.setDamage(0f);
        serverLevel.addFreshEntity(bolt);
    }

    private void resetProcessing() {
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        currentRecipe = null;
        setChanged();
    }

    private void updateRunningState() {
        boolean shouldRun = getSpeed() != 0;
        BlockState state = getBlockState();
        if (state.hasProperty(ElectrolyzerBlock.RUNNING) && state.getValue(ElectrolyzerBlock.RUNNING) != shouldRun) {
            level.setBlock(worldPosition, state.setValue(ElectrolyzerBlock.RUNNING, shouldRun), 3);
        }
    }

    // ========== 配方（数据包驱动，RecipeManager 统一查询） ==========

    @Nullable
    private ElectrolysisRecipe findRecipe(FluidStack input) {
        if (level == null || input.isEmpty()) return null;
        for (RecipeHolder<ElectrolysisRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.ELECTROLYSIS_TYPE.get())) {
            ElectrolysisRecipe recipe = holder.value();
            if (recipe.input().getFluid() == input.getFluid()) return recipe;
        }
        return null;
    }

    private boolean canProcess(ElectrolysisCellBlockEntity cell) {
        if (getSpeed() == 0) return false;
        FluidStack input = cell.getInputTank().getFluid();
        ElectrolysisRecipe recipe = findRecipe(input);
        if (recipe == null) return false;
        if (input.getAmount() < recipe.input().getAmount()) return false;
        return hasOutputSpace(cell, recipe);
    }

    private boolean isValid(ElectrolysisCellBlockEntity cell, @Nullable ElectrolysisRecipe recipe) {
        if (recipe == null || getSpeed() == 0) return false;
        FluidStack input = cell.getInputTank().getFluid();
        if (input.isEmpty() || input.getFluid() != recipe.input().getFluid()) return false;
        if (input.getAmount() < recipe.input().getAmount()) return false;
        return hasOutputSpace(cell, recipe);
    }

    /**
     * 产物槽必须为空或是同种流体，且<b>剩余空间能完整放下这一批产物</b>
     * （否则 {@code fill} 会被储罐容量截断：产物凭空消失，之后罐子满了还会永久卡在 100%，
     *  表现为「JEI 说产出 9956 mB，实际只出现罐子容量那么多」）。
     *
     * <p>★ 1.0.86 修：旧实现里空罐直接 {@code continue} 跳过容量检查，等于默认「空罐空间无限」。
     * 一旦储罐容量小于单批产物量（0.82 的 36 mB 水 → 44800/22400 mB，而槽容量只有 2000），
     * 第一批产物被截断、第二批开始判定无空间 → 机器卡死在 100%，与 JEI 显示彻底对不上。</p>
     */
    private boolean hasOutputSpace(ElectrolysisCellBlockEntity cell, ElectrolysisRecipe recipe) {
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size(); i++) {
            SmartFluidTank tank = cell.getOutputTank(i);
            if (tank == null) return false;
            FluidStack output = outputs.get(i);
            FluidStack existing = tank.getFluid();
            // 空罐也要检查容量：不能"假装放得下"（见方法注释）
            if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, output)) return false;
            if (tank.getSpace() < output.getAmount()) return false;
        }
        return true;
    }

    private void tryStartProcessing(ElectrolysisCellBlockEntity cell) {
        if (!canProcess(cell)) return;
        ElectrolysisRecipe recipe = findRecipe(cell.getInputTank().getFluid());
        if (recipe == null) return;
        currentRecipe = recipe;

        int speedLevel = Math.max(1, Math.round(Math.abs(getSpeed()) / 16f));
        int duration = Math.max(2, recipe.processingTime() / speedLevel);
        processingTime = duration;
        processingDuration = duration;
        progress = 0f;
        setChanged();
        sendData();
    }

    private void completeProcessing(ElectrolysisCellBlockEntity cell) {
        if (level == null || level.isClientSide) return;
        ElectrolysisRecipe recipe = currentRecipe;
        if (recipe == null) {
            resetProcessing();
            return;
        }

        cell.getInputTank().drain(recipe.input().getAmount(), IFluidHandler.FluidAction.EXECUTE);
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size(); i++) {
            SmartFluidTank tank = cell.getOutputTank(i);
            if (tank != null) {
                tank.fill(outputs.get(i).copy(), IFluidHandler.FluidAction.EXECUTE);
            }
        }

        level.playSound(null, worldPosition, SoundEvents.BREWING_STAND_BREW,
                SoundSource.BLOCKS, 0.3f, 1.4f);
        spawnCompletionLightning();

        resetProcessing();
        sendData();
    }

    // ========== 护目镜信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        boolean running = getSpeed() != 0;
        tooltip.add(Component.translatable(running
                        ? "info.synthesis.electrolyzer.running"
                        : "info.synthesis.electrolyzer.idle")
                .withStyle(ChatFormatting.GRAY));

        ElectrolysisCellBlockEntity cell = getCell();
        if (cell == null) {
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.no_cell"));
            return true;
        }

        if (processingTime > 0 && currentRecipe != null) {
            int pct = (int) (progress * 100);
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.progress", pct));
            return true;
        }

        // ===== 未处理诊断 =====
        FluidStack input = cell.getInputTank().getFluid();
        ElectrolysisRecipe recipe = findRecipe(input);
        if (getSpeed() == 0) {
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.no_speed"));
        } else if (recipe == null) {
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.no_recipe"));
        } else if (input.getAmount() < recipe.input().getAmount()) {
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.no_input"));
        } else if (!hasOutputSpace(cell, recipe)) {
            tooltip.add(Component.translatable("info.synthesis.electrolyzer.no_space"));
        }
        return true;
    }

    // ========== NBT ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putFloat("Progress", progress);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        processingTime = tag.getInt("ProcessingTime");
        processingDuration = tag.getInt("ProcessingDuration");
        progress = tag.getFloat("Progress");
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }
}
