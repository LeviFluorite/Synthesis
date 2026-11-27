package com.zhushi.synthesis.content.liquefier;

import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * 液化器（冷却器）方块实体 — 被动气体冷凝，无需 RPM 和热源。
 *
 * <p>产率 = 配方单批速度 × 结构加速倍率：
 * <ul>
 *   <li>单批速度：{@code synthesis:liquefaction} 配方的 {@code processing_time}
 *       （数据包单一数据源，JEI 与实际同源）；</li>
 *   <li>结构加速：{@link #getStructureSpeedMultiplier()} = 宽² ×（高-1），
 *       最小塔 1×1×2 为 1 倍（与旧版完全一致），默认最大塔 3×3×8 为 63 倍。
 *       实现在同一 tick 内串接结算多批（塔格越多、冷凝层越多，同 tick 能走完的批次越多）。</li>
 * </ul>
 */
public class LiquefierTankBlockEntity extends SynthesisTankBlockEntity {

    // ========== 结构加速参数 ==========

    /** 结构加速基线：最小塔 1×1×2 恰好 1 倍（与旧版速度一致，不动老存档） */
    private static final int BASE_HEIGHT = 2;

    /** 液化音效节流（tick）：高倍率塔每 tick 都可能结算完一批，不能每批都响 */
    private static final int SOUND_COOLDOWN_TICKS = 10;

    /** 单 tick 最多结算批数，纯防御（默认最大塔 63 批/tick） */
    private static final int MAX_BATCHES_PER_TICK = 256;

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public int processingDuration = -1;
    public boolean isCoalGasMode = false;
    public boolean isEthyleneMode = false;
    public boolean isAirMode = false;

    /** 上一次播放液化音效的游戏刻（不持久化） */
    private long lastSoundTick = Long.MIN_VALUE / 2;

    /** 数据包节流（tick，不持久化）：高倍率塔每 tick 都出料，不能每 tick 都 sendData */
    private int dataSyncCooldown = 0;

    // ========== 构造 ==========

    public LiquefierTankBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.LIQUEFIER_TANK.get(), pos, state);
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.LIQUEFIER_TANK.get(),
                (LiquefierTankBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }

    // ========== 结构加速 ==========

    /**
     * 结构加速倍率 = 底面积（宽²）× 冷凝层数（高-1）。
     *
     * <p>倍率表（默认配置 distillationColumnHeight = 8）：</p>
     * <pre>
     *   1×1×2  =  1 倍   （最小塔，与旧版一致）
     *   2×2×2  =  4 倍
     *   3×3×2  =  9 倍
     *   3×3×4  = 27 倍
     *   3×3×8  = 63 倍   （默认最大塔）
     * </pre>
     *
     * <p>宽度/高度是多方块结构尺寸，由控制器物品转换 Create 储罐时写入所有格子，
     * 与“塔顶进气、塔底出液”的结构语义对应：面积越大、层数越多，单 tick 能冷凝的量越多。</p>
     */
    public int getStructureSpeedMultiplier() {
        int w = Math.max(1, width);
        int h = Math.max(BASE_HEIGHT, height);
        return Math.max(1, w * w * (h - 1));
    }

    // ========== 抽象方法实现 ==========

    @Override
    protected Block getTankBlock() {
        return SynthesisBlocks.LIQUEFIER_TANK.get();
    }

    @Override
    protected void tickProcessing() {
        if (level == null) return;
        if (dataSyncCooldown > 0) dataSyncCooldown--;

        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return;

        // 每 tick 重新解析配方（输入气体种类可能在处理途中被换掉）
        LiquefactionRecipe recipe = findRecipe(topBE.tankInventory.getFluid());
        if (recipe == null || !canRunBatch(recipe, topBE)) {
            resetProcessing();
            return;
        }

        detectRecipe(topBE.tankInventory.getFluid());

        if (processingTime <= 0) startBatch(recipe);

        // ★ 结构加速：本 tick 可结算的“配方 tick 数”
        //   = 宽² ×（高-1）。1×1×2 = 1（与旧版逐 tick 递减完全一致）；
        //   高倍率塔用同一 tick 内串接结算多批实现“并行”，平均产率 = 倍率 × 单批产率。
        int budget = getStructureSpeedMultiplier();
        boolean produced = false;
        int batches = 0;

        while (budget > 0 && batches < MAX_BATCHES_PER_TICK) {
            int step = Math.min(budget, processingTime);
            processingTime -= step;
            budget -= step;
            progress = 1f - (float) processingTime / Math.max(1, processingDuration);
            if (processingTime > 0) break;

            // 一批完成：塔顶扣气 → 塔底出液
            topBE.tankInventory.drain(recipe.input().getAmount(), IFluidHandler.FluidAction.EXECUTE);
            tankInventory.fill(recipe.output().copy(), IFluidHandler.FluidAction.EXECUTE);
            produced = true;
            batches++;

            // 同一 tick 内继续下一批前，先确认输入/输出还够（放不下就停在 0%，不吞料）
            if (budget <= 0) break;
            if (!canRunBatch(recipe, topBE)) break;
            startBatch(recipe);
        }

        if (produced) {
            playLiquefySound();
            setChanged();
            // 普通塔一批 10 tick，冷却不会挡住它；高倍率塔最多每 4 tick 发一次包
            if (dataSyncCooldown <= 0) {
                sendData();
                dataSyncCooldown = 4;
            }
        }
    }

    /** 开始一批：记录本批总时长与倒计时 */
    private void startBatch(LiquefactionRecipe recipe) {
        processingDuration = Math.max(1, recipe.processingTime());
        processingTime = processingDuration;
        progress = 0f;
    }

    /** 清空处理状态（不动输入/输出罐内容） */
    private void resetProcessing() {
        if (processingTime == -1 && processingDuration == -1 && progress == 0f) return;
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        setChanged();
    }

    /**
     * 这一批现在能不能跑：塔顶气体够、塔底罐能接。
     *
     * <p>注意：空罐也要走容量检查（{@code getSpace() >= output.amount}），
     * 不能“空罐就当无限空间”——那是电解器产物被截断的旧坑。
     * 液化单批产物只有 5 mB（空气 1 mB），而最小罐容量 8000 mB，正常不会触发。</p>
     */
    private boolean canRunBatch(LiquefactionRecipe recipe, LiquefierTankBlockEntity topBE) {
        FluidStack inputFluid = topBE.tankInventory.getFluid();
        if (inputFluid.isEmpty() || inputFluid.getFluid() != recipe.input().getFluid()) return false;
        if (inputFluid.getAmount() < recipe.input().getAmount()) return false;

        // 底部输出罐若已有其他流体则拒绝（否则产物 fill 失败、输入被白白消耗）
        FluidStack existing = tankInventory.getFluid();
        if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, recipe.output())) return false;
        return tankInventory.getSpace() >= recipe.output().getAmount();
    }

    /** 音效节流：最多每 {@link #SOUND_COOLDOWN_TICKS} tick 响一次 */
    private void playLiquefySound() {
        if (level == null) return;
        long now = level.getGameTime();
        if (now - lastSoundTick < SOUND_COOLDOWN_TICKS) return;
        lastSoundTick = now;
        level.playSound(null, getController(), SoundEvents.BREWING_STAND_BREW,
                SoundSource.BLOCKS, 0.5f, 1.0f);
    }

    // ========== 顶层访问 ==========

    @Nullable
    private LiquefierTankBlockEntity getTopBE() {
        if (level == null || height < 2) return null;
        BlockPos topPos = getController().above(height - 1);
        BlockEntity be = level.getBlockEntity(topPos);
        if (be instanceof LiquefierTankBlockEntity tankBE && tankBE.getController().equals(getController())) {
            return tankBE;
        }
        return null;
    }

    // ========== 配方查找（数据包驱动，RecipeManager 统一查询） ==========

    /** 根据顶层输入流体查找液化配方（数值均从数据包配方读取，JEI 与实际永不脱节） */
    @Nullable
    private LiquefactionRecipe findRecipe(FluidStack inputFluid) {
        if (inputFluid.isEmpty() || level == null) return null;
        for (RecipeHolder<LiquefactionRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_TYPE.get())) {
            LiquefactionRecipe recipe = holder.value();
            if (recipe.input().getFluid() == inputFluid.getFluid()) {
                return recipe;
            }
        }
        return null;
    }

    // ========== 配方检测 ==========

    /** 记录进气种类（历史字段，保留供旧存档 NBT 兼容；现在渲染不依赖它） */
    private void detectRecipe(FluidStack inputFluid) {
        isCoalGasMode = inputFluid.getFluid() == SynthesisFluids.COAL_GAS.get();
        isEthyleneMode = inputFluid.getFluid() == SynthesisFluids.ETHYLENE.get();
        isAirMode = inputFluid.getFluid() == SynthesisFluids.AIR.get();
    }

    // ========== Goggle 信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        if (!isController()) return true;

        LiquefierTankBlockEntity topBE = getTopBE();
        FluidStack input = topBE != null ? topBE.tankInventory.getFluid() : FluidStack.EMPTY;
        LiquefactionRecipe recipe = findRecipe(input);
        int multiplier = getStructureSpeedMultiplier();

        if (processingTime >= 0) {
            int pct = (Math.round(progress * 100) / 5) * 5;
            // 模式名从输入流体推导（LiquefactionRecipe 单一数据源，新增配方自动生效）
            String mode = "液化";
            if (recipe != null) {
                mode = Component.translatable(input.getFluid().getFluidType().getDescriptionId(input))
                        .getString() + "液化";
            }
            tooltip.add(Component.literal(SPACING + "模式: ")
                    .append(Component.literal(mode))
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal(SPACING + "进度: " + pct + "%")
                    .withStyle(ChatFormatting.GREEN));
        }

        if (multiplier > 1) {
            tooltip.add(Component.literal(SPACING + "结构加速: ×" + multiplier)
                    .withStyle(ChatFormatting.AQUA));
        }
        if (recipe != null) {
            // 实际气体吞吐（含结构倍率）：倍率 × 每批进气量 / 每批时长
            double gasPerTick = (double) recipe.input().getAmount() * multiplier
                    / Math.max(1, recipe.processingTime());
            tooltip.add(Component.literal(SPACING
                            + String.format(Locale.ROOT, "液化速度: %.1f mB/t 气体", gasPerTick))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        processingTime = tag.getInt("ProcessingTime");
        processingDuration = tag.getInt("ProcessingDuration");
        progress = tag.getFloat("Progress");
        isCoalGasMode = tag.getBoolean("CoalGasMode");
        isEthyleneMode = tag.getBoolean("EthyleneMode");
        isAirMode = tag.getBoolean("AirMode");
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putFloat("Progress", progress);
        tag.putBoolean("CoalGasMode", isCoalGasMode);
        tag.putBoolean("EthyleneMode", isEthyleneMode);
        tag.putBoolean("AirMode", isAirMode);
    }
}
