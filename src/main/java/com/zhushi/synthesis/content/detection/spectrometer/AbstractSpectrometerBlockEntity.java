package com.zhushi.synthesis.content.detection.spectrometer;

import com.simibubi.create.api.boiler.BoilerHeater;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.detection.ResearchNoteItem;
import com.zhushi.synthesis.content.detection.SampleVialItem;
import com.zhushi.synthesis.content.detection.Substance;
import com.zhushi.synthesis.content.detection.SynthesisSubstances;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * 检测仪（质谱仪 / 氢谱仪）的公共方块实体逻辑。
 *
 * <p>两台机器的处理流程完全一致，差别只有三点，由子类给出：
 * <ul>
 *   <li>{@link #baseProcessingTime()}：200 tick（质谱）/ 300 tick（氢谱）；</li>
 *   <li>{@link #requiresHeat()}：氢谱仪要求正下方 {@link BoilerHeater#findHeat} &gt; 0；</li>
 *   <li>{@link #resultItem()}：产出的笔记物品（{@code mass_spec_note} / {@code nmr_note}）。</li>
 * </ul>
 *
 * <p>槽位：0 = 样品瓶输入，1 = 笔记输出。样品在处理完成时被<b>消耗 1 瓶</b>，
 * 同时<b>回收 1 个空样品瓶</b>（普通 {@code synthesis:sample_vial}，清空 CUSTOM_DATA）：
 * 优先放回输入槽；输入槽被占（自动化一次叠放多瓶 / 玩家整叠放入）时改掉落到机器旁，绝不吞瓶；
 * 读取瓶内 {@link FluidStack} 后经 {@link SynthesisSubstances#byFluid} 反查物质：
 * <ul>
 *   <li>查到 → 产出带 {@code substanceId} 的笔记；</li>
 *   <li>查不到 → 不处理、不消耗，护目镜显示「未知样品」并给出提示（不崩溃）。</li>
 * </ul>
 *
 * <p>处理时间 = 基础时间 / 转速档位，转速档位 = max(1, round(|RPM| / 16))，
 * 与电解器 / 反应器的「每 16 RPM 一档」口径一致。
 */
public abstract class AbstractSpectrometerBlockEntity extends KineticBlockEntity {

    /** 输入槽：样品瓶。 */
    public static final int INPUT_SLOT = 0;
    /** 输出槽：检测笔记。 */
    public static final int OUTPUT_SLOT = 1;

    /** 每转 16 RPM 提速一档（与电解器一致）。 */
    private static final float RPM_PER_SPEED_LEVEL = 16f;
    /** 转速视为 0 的容差。 */
    private static final float SPEED_EPSILON = 1e-4f;
    /** 进度同步间隔（tick）。 */
    private static final int SYNC_RATE = 10;
    /** 检测中「读数滴答」的间隔（tick）：1 秒一次，像仪器在扫谱。 */
    private static final int RUNNING_SOUND_INTERVAL = 20;
    /** 热源显示上限，防止跨模组热值过大撑爆 tooltip。 */
    private static final int MAX_DISPLAYED_HEAT = 100;

    private static final String NBT_ITEMS = "Items";
    private static final String NBT_PROCESSING_TIME = "ProcessingTime";
    private static final String NBT_PROCESSING_DURATION = "ProcessingDuration";
    private static final String NBT_PROGRESS = "Progress";
    private static final String NBT_HEAT = "Heat";
    private static final String NBT_SUBSTANCE = "Substance";

    /** 护目镜 / 红石面板用的运行状态。 */
    public enum Status {
        /** 没有样品瓶。 */
        IDLE("info.synthesis.spectrometer.status.idle"),
        /** 样品瓶里没有流体。 */
        EMPTY_VIAL("info.synthesis.spectrometer.status.empty_vial"),
        /** 有样品但没接转速。 */
        NO_SPEED("info.synthesis.spectrometer.status.no_speed"),
        /** 有样品但正下方没有热源（仅氢谱仪）。 */
        NO_HEAT("info.synthesis.spectrometer.status.no_heat"),
        /** 冷却剂不够（氢谱仪：液氮）。 */
        NO_COOLANT("info.synthesis.spectrometer.status.no_coolant"),
        /** 样品流体在物质表里查不到。 */
        UNKNOWN_SAMPLE("info.synthesis.spectrometer.status.unknown"),
        /** 产物槽放不下 / 物质不匹配。 */
        OUTPUT_FULL("info.synthesis.spectrometer.status.output_full"),
        /** 条件齐全，下一 tick 开工。 */
        READY("info.synthesis.spectrometer.status.ready"),
        /** 正在检测。 */
        PROCESSING("info.synthesis.spectrometer.status.processing");

        private final String translationKey;

        Status(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    // ========== 库存 ==========

    public ItemStackHandler itemInventory;

    // ========== 处理状态（需要同步给客户端画护目镜）==========

    /** 剩余处理 tick；-1 = 空闲。 */
    public int processingTime = -1;
    /** 本次处理总 tick（用于进度百分比）。 */
    public int processingDuration = -1;
    /** 0..1 进度。 */
    public float progress = 0f;
    /** 正下方有效热值（仅氢谱仪有意义；服务端刷新后同步给客户端）。 */
    public int heatValue = 0;

    /** 本次处理的物质 id（处理中才有值）。 */
    @Nullable
    private ResourceLocation currentSubstanceId;

    private int syncCooldown = 0;

    /** 「读数滴答」冷却（仅服务端用）。 */
    private int runningSoundCooldown = 0;

    protected AbstractSpectrometerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        itemInventory = createItemInventory();
    }

    // ========== 子类差异 ==========

    /** 基础处理时间（tick，未计转速提速）。 */
    protected abstract int baseProcessingTime();

    /** 是否要求正下方有热源（{@link BoilerHeater#findHeat} &gt; 0）。 */
    protected abstract boolean requiresHeat();

    /** 检测产物（质谱笔记 / 氢谱笔记）。 */
    protected abstract Item resultItem();

    // ========== 冷却剂（子类按需覆写；质谱仪不需要） ==========

    /** 运行时是否需要冷却剂（氢谱仪：液氮）。 */
    protected boolean needsCoolant() {
        return false;
    }

    /** 冷却剂是否够用（空罐 = false）。 */
    protected boolean hasCoolant() {
        return true;
    }

    /** 处理中每 tick 调用：子类按自己的节奏扣冷却剂。 */
    protected void consumeCoolantTick() {
    }

    /** 护目镜追加冷却剂信息。 */
    protected void appendCoolantTooltip(List<Component> tooltip) {
    }

    // ========== 初始化 ==========

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        // 不需要额外 behaviour
    }

    private ItemStackHandler createItemInventory() {
        return new ItemStackHandler(2) {
            @Override
            protected void onContentsChanged(int slot) {
                setChanged();
                if (level != null && !level.isClientSide) {
                    sendData();
                }
            }

            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                // 0 只收样品瓶；1 是机器产物槽，不接外部插入
                return slot == INPUT_SLOT && stack.is(SynthesisItems.SAMPLE_VIAL.get());
            }
        };
    }

    // ========== 库存访问（方块交互 / 护目镜 / 掉落用） ==========

    public ItemStackHandler getItemInventory() {
        return itemInventory;
    }

    public ItemStack getInputStack() {
        return itemInventory.getStackInSlot(INPUT_SLOT);
    }

    public ItemStack getOutputStack() {
        return itemInventory.getStackInSlot(OUTPUT_SLOT);
    }

    /** 输入槽是否还能放样品瓶。 */
    public boolean canInsertSample() {
        return itemInventory.getStackInSlot(INPUT_SLOT).isEmpty();
    }

    /** 尝试放入样品瓶，返回没放进去的余量。 */
    public ItemStack insertSample(ItemStack stack) {
        return itemInventory.insertItem(INPUT_SLOT, stack, false);
    }

    /** 取出产物槽（整组）。 */
    public ItemStack extractOutput() {
        ItemStack out = itemInventory.getStackInSlot(OUTPUT_SLOT);
        if (out.isEmpty()) return ItemStack.EMPTY;
        return itemInventory.extractItem(OUTPUT_SLOT, out.getCount(), false);
    }

    /** 取回还没处理的样品瓶（未知样品 / 拆机时用）。 */
    public ItemStack extractInput() {
        ItemStack in = itemInventory.getStackInSlot(INPUT_SLOT);
        if (in.isEmpty()) return ItemStack.EMPTY;
        return itemInventory.extractItem(INPUT_SLOT, in.getCount(), false);
    }

    /** 输入或输出槽是否有东西（空手右键时判断要不要响应）。 */
    public boolean hasAnyItem() {
        return !getInputStack().isEmpty() || !getOutputStack().isEmpty();
    }

    /** 拆方块时把内容物撒出来（服务端调用）。 */
    public void dropContents() {
        if (level == null || level.isClientSide) return;
        for (int slot = 0; slot < itemInventory.getSlots(); slot++) {
            ItemStack stack = itemInventory.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                Block.popResource(level, worldPosition, stack);
                itemInventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    // ========== 样品 → 物质 ==========

    /** 读取输入槽样品瓶里的流体；空槽 / 空瓶返回 {@link FluidStack#EMPTY}。 */
    public FluidStack getInputFluid() {
        ItemStack input = getInputStack();
        if (input.isEmpty()) return FluidStack.EMPTY;
        HolderLookup.Provider registries = level != null ? level.registryAccess() : null;
        return SampleVialItem.getFluid(input, registries);
    }

    /**
     * 综合当前状态（服务端处理判定 + 客户端护目镜共用）。
     *
     * <p>只依赖已同步的字段（库存 / 进度 / 热值）与本机转速，两端结论一致。
     */
    public Status getStatus() {
        if (processingTime > 0) return Status.PROCESSING;

        ItemStack input = getInputStack();
        if (input.isEmpty()) return Status.IDLE;

        FluidStack fluid = getInputFluid();
        if (fluid.isEmpty()) return Status.EMPTY_VIAL;

        if (Math.abs(getSpeed()) < SPEED_EPSILON) return Status.NO_SPEED;
        if (requiresHeat() && heatValue <= 0) return Status.NO_HEAT;
        if (needsCoolant() && !hasCoolant()) return Status.NO_COOLANT;

        Optional<Substance> substance = SynthesisSubstances.byFluid(fluid.getFluid());
        if (substance.isEmpty()) return Status.UNKNOWN_SAMPLE;

        if (!canAcceptOutput(substance.get().id())) return Status.OUTPUT_FULL;
        return Status.READY;
    }

    /**
     * 当前样品对应的物质（处理中优先用已锁定的物质 id，否则按输入流体反查）。
     *
     * @return 查不到时返回 {@code null}（无样品 / 未知样品）
     */
    @Nullable
    private Substance resolveSample() {
        ResourceLocation locked = currentSubstanceId;
        if (locked != null) {
            Substance substance = SynthesisSubstances.get(locked);
            if (substance != null) return substance;
        }
        FluidStack fluid = getInputFluid();
        if (fluid.isEmpty()) return null;
        return SynthesisSubstances.byFluid(fluid.getFluid()).orElse(null);
    }

    /** 产物槽能否再放一张该物质的笔记（空槽 / 同物种笔记且没堆满）。 */
    protected boolean canAcceptOutput(ResourceLocation substanceId) {
        ItemStack out = itemInventory.getStackInSlot(OUTPUT_SLOT);
        if (out.isEmpty()) return true;
        if (!out.is(resultItem())) return false;
        if (!substanceId.equals(ResearchNoteItem.getSubstanceId(out))) return false;
        return out.getCount() < out.getMaxStackSize();
    }

    /** 转速档位：每 16 RPM 一档，至少 1 档。 */
    protected int speedLevel() {
        return Math.max(1, Math.round(Math.abs(getSpeed()) / RPM_PER_SPEED_LEVEL));
    }

    // ========== 刻处理 ==========

    @Override
    public void tick() {
        super.tick();
        if (!hasLevel()) return;

        // 热源只在服务端查询，随后随 NBT 同步给客户端（客户端不查注册表，避免两端不一致）
        if (!level.isClientSide && requiresHeat()) {
            heatValue = detectHeat();
        }

        if (level.isClientSide) return;

        if (syncCooldown > 0) syncCooldown--;

        if (processingTime > 0) {
            if (isProcessingValid()) {
                processingTime--;
                processingDuration = Math.max(1, processingDuration);
                progress = 1f - (float) processingTime / processingDuration;
                consumeCoolantTick();
                // 检测中的「读数滴答」：音高随进度升高，听感上像仪器在扫谱
                if (runningSoundCooldown > 0) {
                    runningSoundCooldown--;
                }
                if (runningSoundCooldown <= 0) {
                    runningSoundCooldown = RUNNING_SOUND_INTERVAL;
                    playRunningSound();
                }
                if (processingTime <= 0) {
                    completeProcessing();
                }
            } else {
                // 样品被拿走 / 转速或热源消失 / 产物槽被占：中断，不消耗样品
                resetProcessing();
            }
        } else {
            tryStartProcessing();
        }

        if (syncCooldown == 0) {
            sendData();
            syncCooldown = SYNC_RATE;
        }
    }

    /** 正下方热源：Create 公开的 {@link BoilerHeater#findHeat}，&gt; 0 才算热源。 */
    private int detectHeat() {
        if (level == null) return 0;
        BlockPos heaterPos = worldPosition.below();
        if (level.isOutsideBuildHeight(heaterPos)) return 0;
        float heat = BoilerHeater.findHeat(level, heaterPos, level.getBlockState(heaterPos));
        if (heat <= 0) return 0;
        return Math.min(MAX_DISPLAYED_HEAT, (int) Math.ceil(heat));
    }

    private boolean isProcessingValid() {
        if (Math.abs(getSpeed()) < SPEED_EPSILON) return false;
        if (requiresHeat() && heatValue <= 0) return false;
        if (needsCoolant() && !hasCoolant()) return false;

        FluidStack fluid = getInputFluid();
        if (fluid.isEmpty()) return false;

        Optional<Substance> substance = SynthesisSubstances.byFluid(fluid.getFluid());
        if (substance.isEmpty()) return false;
        if (currentSubstanceId == null || !currentSubstanceId.equals(substance.get().id())) return false;

        return canAcceptOutput(currentSubstanceId);
    }

    private void tryStartProcessing() {
        if (level == null || level.isClientSide) return;
        if (getStatus() != Status.READY) return;

        FluidStack fluid = getInputFluid();
        if (fluid.isEmpty()) return;
        Optional<Substance> substance = SynthesisSubstances.byFluid(fluid.getFluid());
        if (substance.isEmpty()) return;

        int duration = Math.max(1, baseProcessingTime() / speedLevel());
        currentSubstanceId = substance.get().id();
        processingTime = duration;
        processingDuration = duration;
        progress = 0f;
        runningSoundCooldown = 0;
        playStartSound();
        setChanged();
        sendData();
    }

    private void completeProcessing() {
        ResourceLocation substanceId = currentSubstanceId;
        if (substanceId == null || !canAcceptOutput(substanceId)) {
            resetProcessing();
            return;
        }

        ItemStack note = ResearchNoteItem.create(resultItem(), substanceId);
        ItemStack existing = itemInventory.getStackInSlot(OUTPUT_SLOT);
        if (existing.isEmpty()) {
            itemInventory.setStackInSlot(OUTPUT_SLOT, note);
        } else if (existing.is(resultItem())
                && substanceId.equals(ResearchNoteItem.getSubstanceId(existing))
                && existing.getCount() < existing.getMaxStackSize()) {
            existing.grow(1);
            itemInventory.setStackInSlot(OUTPUT_SLOT, existing);
        } else {
            // 理论上 canAcceptOutput 已挡住，兜底不产出也不消耗
            resetProcessing();
            return;
        }

        // 处理完成才消耗 1 瓶样品（样品被消耗），随后把空瓶回收给玩家。
        // 只有确实取走了一瓶才返还空瓶，防止异常情况下「没消耗却凭空多出瓶子」。
        ItemStack consumed = itemInventory.extractItem(INPUT_SLOT, 1, false);
        if (!consumed.isEmpty()) {
            returnEmptyVial();
        }

        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.BREWING_STAND_BREW,
                    SoundSource.BLOCKS, 0.3f, 1.6f);
            // 完成提示音：一声轻脆的「叮」，比单纯的酿造音更像仪器出结果
            level.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.BLOCKS, 0.35f, 1.9f);
        }

        resetProcessing();
        setChanged();
        sendData();
    }

    /** 开始检测：机械启动音。 */
    private void playStartSound() {
        if (level == null || level.isClientSide) {
            return;
        }
        level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.55f, 1.4f);
    }

    /** 检测中：每秒一次「读数滴答」，音高随进度从 1.05 升到 1.5（听感上像在扫谱）。 */
    private void playRunningSound() {
        if (level == null || level.isClientSide) {
            return;
        }
        float clamped = Math.max(0f, Math.min(1f, progress));
        level.playSound(null, worldPosition, SoundEvents.COMPARATOR_CLICK,
                SoundSource.BLOCKS, 0.22f, 1.05f + 0.45f * clamped);
    }

    /**
     * 分析完成后把 <b>空样品瓶</b>（普通 {@code synthesis:sample_vial}，无 CUSTOM_DATA）还给玩家。
     *
     * <p>优先并回输入槽：正常情况下耗掉那 1 瓶后输入槽正好空出来，空瓶就落回原位，
     * 玩家直接拿走装下一份样品。若输入槽仍被占（例如自动化一次塞进整叠同样品的瓶子，
     * 消耗 1 瓶后还剩 n-1 瓶；空瓶与满瓶 CUSTOM_DATA 不同无法堆叠），
     * 则<b>掉落到机器旁</b>，不吞瓶、也不去挤占产物槽。
     */
    private void returnEmptyVial() {
        ItemStack emptyVial = new ItemStack(SynthesisItems.SAMPLE_VIAL.get());
        ItemStack leftover = itemInventory.insertItem(INPUT_SLOT, emptyVial, false);
        if (!leftover.isEmpty() && level != null) {
            Block.popResource(level, worldPosition, leftover);
        }
    }

    private void resetProcessing() {
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        currentSubstanceId = null;
        runningSoundCooldown = 0;
        setChanged();
    }

    // ========== 护目镜 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        tooltip.add(Component.translatable("info.synthesis.spectrometer.header")
                .withStyle(ChatFormatting.DARK_GRAY));

        Status status = getStatus();
        tooltip.add(Component.translatable(status.translationKey()));

        // 样品物质名（能识别时）：走物质数据的翻译键，客户端按当前语言显示
        Substance sample = resolveSample();
        if (sample != null) {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.sample", sample.displayName()));
        }

        // 转速
        float speed = Math.abs(getSpeed());
        if (speed < SPEED_EPSILON) {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.speed.none"));
        } else {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.speed", Math.round(speed)));
        }

        // 热源
        if (requiresHeat()) {
            if (heatValue > 0) {
                tooltip.add(Component.translatable("info.synthesis.spectrometer.heat", heatValue));
            } else {
                tooltip.add(Component.translatable("info.synthesis.spectrometer.heat.none"));
            }
        } else {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.heat.not_required"));
        }

        // 冷却剂（氢谱仪）
        appendCoolantTooltip(tooltip);

        // 处理进度
        if (status == Status.PROCESSING) {
            int percent = (int) (progress * 100f);
            tooltip.add(Component.translatable("info.synthesis.spectrometer.progress", percent));
        }

        // 产物
        ItemStack out = getOutputStack();
        if (!out.isEmpty()) {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.output", out.getHoverName()));
        }

        // 未知样品：额外提示一句原因
        if (status == Status.UNKNOWN_SAMPLE) {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.unknown_hint"));
        }

        return true;
    }

    // ========== NBT ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put(NBT_ITEMS, itemInventory.serializeNBT(registries));
        tag.putInt(NBT_PROCESSING_TIME, processingTime);
        tag.putInt(NBT_PROCESSING_DURATION, processingDuration);
        tag.putFloat(NBT_PROGRESS, progress);
        tag.putInt(NBT_HEAT, heatValue);
        if (currentSubstanceId != null) {
            tag.putString(NBT_SUBSTANCE, currentSubstanceId.toString());
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);

        if (tag.contains(NBT_ITEMS, Tag.TAG_COMPOUND)) {
            itemInventory.deserializeNBT(registries, tag.getCompound(NBT_ITEMS));
        }
        processingTime = tag.getInt(NBT_PROCESSING_TIME);
        processingDuration = tag.getInt(NBT_PROCESSING_DURATION);
        progress = tag.getFloat(NBT_PROGRESS);
        heatValue = tag.getInt(NBT_HEAT);

        if (tag.contains(NBT_SUBSTANCE, Tag.TAG_STRING)) {
            currentSubstanceId = ResourceLocation.tryParse(tag.getString(NBT_SUBSTANCE));
        } else {
            currentSubstanceId = null;
        }
        if (processingTime < 0) {
            currentSubstanceId = null;
        }
    }
}
