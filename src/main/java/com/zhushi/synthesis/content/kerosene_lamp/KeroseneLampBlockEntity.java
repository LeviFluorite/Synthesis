package com.zhushi.synthesis.content.kerosene_lamp;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisFluids;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class KeroseneLampBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int CAPACITY = 2000;              // 2桶
    private static final int CONSUMPTION_INTERVAL = 20;   // 每20tick（1秒）消耗1mB
    private static final String SPACING = "    ";

    /** 动态光源节流：每 20 tick 校验/刷新一次（液量跨档、外部改方块都会在这时被纠正） */
    private static final int LIGHT_UPDATE_INTERVAL = 20;

    /** 液量分档（mB）→ 光照等级。灯本体只保留 6 的基础微光，9/12/15 由 minecraft:light 提供 */
    private static final int LIGHT_TIER_HIGH = 1500;   // ≥1500mB → 15
    private static final int LIGHT_TIER_MID = 1000;    // ≥1000mB → 12
    private static final int LIGHT_TIER_LOW = 500;     // ≥500mB  → 9
    // >0mB → 6

    private static final String NBT_LIGHT_POS = "LightPos";
    private static final String NBT_LIGHT_LEVEL = "LightLevel";

    public SmartFluidTank tankInventory;
    protected IFluidHandler fluidCapability;
    private int burnTickCounter = 0;
    private int lightTickCounter = LIGHT_UPDATE_INTERVAL;  // 首个 tick 立即刷新一次

    /** 我们自己放置的 minecraft:light 位置；null = 当前没有放光 */
    @Nullable
    private BlockPos lightPos;
    /** 放置时光源方块的等级（用于校验“这光确实是我们的”，避免误删别人的光） */
    private int lightLevel;

    public KeroseneLampBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.KEROSENE_LAMP.get(), pos, state);
        tankInventory = createInventory();
        refreshCapability();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.KEROSENE_LAMP.get(),
                (KeroseneLampBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }

    // ========== 流体槽 ==========

    protected SmartFluidTank createInventory() {
        return new SmartFluidTank(CAPACITY, this::onFluidStackChanged);
    }

    protected void onFluidStackChanged(FluidStack newStack) {
        setChanged();
        if (!level.isClientSide) sendData();
    }

    protected void refreshCapability() {
        this.fluidCapability = tankInventory;
    }

    // ========== Tick：消耗燃料 + 节流刷新动态光源 ==========

    public void tick() {
        if (!hasLevel()) return;
        if (level.isClientSide) return;

        BlockState state = getBlockState();
        boolean isLit = state.getValue(KeroseneLampBlock.LIT);

        if (isLit) {
            burnTickCounter++;
            if (burnTickCounter >= CONSUMPTION_INTERVAL) {
                burnTickCounter = 0;
                FluidStack toDrain = new FluidStack(SynthesisFluids.KEROSENE.get(), 1);
                FluidStack drained = tankInventory.drain(toDrain, IFluidHandler.FluidAction.EXECUTE);
                if (drained.isEmpty()) {
                    // 没燃料了 → 熄灭（光源方块由本 tick 末尾的 updateLight 移除）
                    level.setBlock(worldPosition, state.setValue(KeroseneLampBlock.LIT, false), 3);
                }
            }
        } else {
            burnTickCounter = 0;
        }

        // 节流：每 20 tick 校验一次（液量跨档、光源被外部清掉/改动都会在这时纠正）
        if (++lightTickCounter >= LIGHT_UPDATE_INTERVAL) {
            lightTickCounter = 0;
            updateLight();
        }
    }

    // ========== 动态光源（minecraft:light） ==========

    /**
     * 根据「点亮状态 + 液量」在灯旁边（默认朝口前方一格，退化到上方/侧方）放置/更新
     * {@code minecraft:light}，等级分档 15 / 12 / 9 / 6。
     *
     * <p>只在服务端执行；由 tick 节流调用，也可在点亮/熄灭/加燃料后立即调用。</p>
     */
    public void updateLight() {
        if (!hasLevel() || level.isClientSide) return;

        int desired = computeDesiredLightLevel();
        if (desired <= 0) {
            removeLight();
            return;
        }

        // 1) 已有记录：先校验这是不是我们放的光（灯方块类型 + 等级一致）
        if (lightPos != null) {
            // 记录位置必须还是灯的相邻格（灯被活塞/结构方块搬走后旧记录会失效）
            if (worldPosition.distManhattan(lightPos) > 1) {
                clearLightRecord();
            } else if (!level.isLoaded(lightPos)) {
                // 目标格所在区块没加载时什么都不做，避免为了刷新光源强制加载区块
                return;
            } else {
                BlockState lightState = level.getBlockState(lightPos);
                if (lightState.is(Blocks.LIGHT) && lightState.getValue(LightBlock.LEVEL) == lightLevel) {
                    if (lightLevel == desired) return;  // 档位没变，什么都不用做
                    level.setBlock(lightPos, lightState.setValue(LightBlock.LEVEL, desired), 3);
                    lightLevel = desired;
                    setChanged();
                    return;
                }
                if (lightState.is(Blocks.LIGHT)) {
                    // 等级被别人改过 → 不认领，放弃这条记录（绝不删别人的光）
                    clearLightRecord();
                } else if (!lightState.isAir()) {
                    // 原位置被别的方块占了 → 放弃记录，另找位置
                    clearLightRecord();
                }
                // 原位置变回空气 → 下面的候选列表会优先放回原位置
            }
        }

        BlockPos target = findLightPosition();
        if (target == null) return;

        level.setBlock(target, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, desired), 3);
        lightPos = target.immutable();
        lightLevel = desired;
        setChanged();
    }

    /**
     * 移除我们放置的光源方块。
     *
     * <p>只删「位置 = 记录位置 且 仍是 light 方块 且 等级 = 记录等级」的那一个，
     * 如果位置被别的光源/方块占用则只清掉自己的记录，不动现场。</p>
     */
    private void removeLight() {
        if (lightPos == null && lightLevel == 0) return;

        BlockPos pos = lightPos;
        int recordedLevel = lightLevel;
        lightPos = null;
        lightLevel = 0;
        setChanged();

        if (pos == null) return;
        if (!level.isLoaded(pos)) return;  // 区块没加载：只清记录，不为此强制加载区块
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == recordedLevel) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private void clearLightRecord() {
        lightPos = null;
        lightLevel = 0;
        setChanged();
    }

    /** 液量分档：≥1500 → 15，≥1000 → 12，≥500 → 9，>0 → 6，否则 0（不亮） */
    private int computeDesiredLightLevel() {
        if (!getBlockState().getValue(KeroseneLampBlock.LIT)) return 0;
        FluidStack fluid = tankInventory.getFluid();
        if (fluid.isEmpty()) return 0;

        int amount = fluid.getAmount();
        if (amount >= LIGHT_TIER_HIGH) return 15;
        if (amount >= LIGHT_TIER_MID) return 12;
        if (amount >= LIGHT_TIER_LOW) return 9;
        return 6;
    }

    /**
     * 找一格可以安全放光的空气格：
     * 朝口前方（朝上放置时就是灯上方一格）→ 方块上方 → 朝口背面 → 水平四邻。
     * 只替换空气，不碰水/植物/别的方块，也绝不占用灯自己的方块位置。
     */
    @Nullable
    private BlockPos findLightPosition() {
        List<BlockPos> candidates = new ArrayList<>(8);

        Direction facing = getBlockState().getValue(KeroseneLampBlock.FACING);
        candidates.add(worldPosition.relative(facing));
        candidates.add(worldPosition.above());
        candidates.add(worldPosition.relative(facing.getOpposite()));
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            candidates.add(worldPosition.relative(direction));
        }

        for (BlockPos candidate : candidates) {
            if (!level.isLoaded(candidate)) continue;
            if (level.getBlockState(candidate).isAir()) return candidate;
        }
        return null;
    }

    /**
     * 方块被真正拆除/替换时移除我们放的光源。
     *
     * <p>{@link SmartBlockEntity#setRemoved()} 只在区块卸载时跳过 {@code remove()}，
     * 所以这里不会在卸载区块时乱改世界；服务器关服时灯方块还在位置上，用方块状态兜底跳过。</p>
     */
    @Override
    public void remove() {
        if (hasLevel() && !level.isClientSide
                && !level.getBlockState(worldPosition).is(SynthesisBlocks.KEROSENE_LAMP.get())) {
            removeLight();
        }
        super.remove();
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        tankInventory = createInventory();

        CompoundTag tankTag = tag.getCompound("TankContent");
        if (tankTag.isEmpty() && tag.contains("FluidStack")) {
            // 兼容参考实现：独立保存的完整 FluidStack NBT（GasCollectorItem 同款键）
            tankTag = new CompoundTag();
            tankTag.put("Fluid", tag.getCompound("FluidStack").copy());
        }
        tankInventory.readFromNBT(registries, tankTag);
        refreshCapability();

        lightPos = tag.contains(NBT_LIGHT_POS) ? BlockPos.of(tag.getLong(NBT_LIGHT_POS)) : null;
        lightLevel = tag.getInt(NBT_LIGHT_LEVEL);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (!tankInventory.isEmpty()) {
            CompoundTag tankTag = tankInventory.writeToNBT(registries, new CompoundTag());
            tag.put("TankContent", tankTag);
            if (tankTag.contains("Fluid")) {
                // 完整 FluidStack NBT 的镜像键（与 GasCollectorItem 一致），方便战利品表/物品侧直接 parse
                tag.put("FluidStack", tankTag.getCompound("Fluid").copy());
            }
        }
        // 点亮状态只为「掉落物恢复」服务，未点亮时不写，避免空灯物品带一堆空组件
        if (hasLevel() && getBlockState().getValue(KeroseneLampBlock.LIT)) {
            tag.putBoolean("IsLit", true);
        }
        // 记录我们自己放的光源位置，拆除时只删这一格
        if (lightPos != null) {
            tag.putLong(NBT_LIGHT_POS, lightPos.asLong());
            tag.putInt(NBT_LIGHT_LEVEL, lightLevel);
        }
    }

    // ========== 网络同步 ==========

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection,
                             ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        read(packet.getTag(), registries, true);
    }

    // ========== 护目镜信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        FluidStack fluid = tankInventory.getFluid();
        if (!fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid)))
                    .append(": " + fluid.getAmount() + "mB / " + tankInventory.getCapacity() + "mB")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.literal(SPACING + "Empty / " + tankInventory.getCapacity() + "mB")
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    // ========== BE 行为 ==========

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}
}
