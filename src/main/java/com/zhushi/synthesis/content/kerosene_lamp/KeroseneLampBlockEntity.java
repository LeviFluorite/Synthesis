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

    /** 光源记录最多允许离灯多远：主光源 1 格，满档补偿光源最多 2 格 */
    private static final int MAX_LIGHT_DISTANCE = 2;

    /** 新格式：光源位置（long[]）+ 各自等级（int[]），支持「主光 + 满油补偿光」两个光源 */
    private static final String NBT_LIGHT_POSITIONS = "LightPositions";
    private static final String NBT_LIGHT_LEVELS = "LightLevels";
    /** 旧版单光源格式（1.1.5 及以前），只读兼容 */
    private static final String NBT_LIGHT_POS = "LightPos";
    private static final String NBT_LIGHT_LEVEL = "LightLevel";

    public SmartFluidTank tankInventory;
    protected IFluidHandler fluidCapability;
    private int burnTickCounter = 0;
    private int lightTickCounter = LIGHT_UPDATE_INTERVAL;  // 首个 tick 立即刷新一次

    /** 我们自己放置的 minecraft:light 光源（最多 2 个：主光 + 满油补偿光） */
    private final List<LightSource> lightSources = new ArrayList<>(2);

    /**
     * 一条光源记录：位置 + 放置时的等级。
     * 等级用于校验「这光确实是我们的」，避免误删别人的 / 被改过档位的光。
     */
    private record LightSource(BlockPos pos, int level) {
    }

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
     * 按「点亮状态 + 液量」在灯旁边放置/更新 {@code minecraft:light}，等级分档 15 / 12 / 9 / 6。
     *
     * <p>放置位置规则（1.1.6 #19：满油照不远、朝墙时被闷在墙洞里）：</p>
     * <ol>
     *   <li><b>主光源</b>：优先沿用上次合法的位置；否则按
     *       「朝口前方（火焰方向）→ 上方 → 背向 → 水平四邻」取第一格
     *       <b>空气且至少有两个可透光邻居</b>的格子——避免把光放进只有一面开口的
     *       墙洞/柜角，光既照不远也溢不出来；实在没有这样的格子时才退回「第一格空气」。</li>
     *   <li><b>满油补偿光</b>（等级 15 时）：再放 1 个光源扩大照亮范围——
     *       壁挂/吊挂灯沿朝口方向再外推一格（光程往前推约 2 格），
     *       落地/桌面灯取同层的一个开放邻格（把桌面/地面照亮范围往外推）。
     *       每盏灯最多 2 个 light，不铺光。</li>
     * </ol>
     *
     * <p>只在服务端执行；由 tick 节流调用，也可在点亮/熄灭/加燃料后立即调用。</p>
     */
    public void updateLight() {
        if (!hasLevel() || level.isClientSide) return;

        int desired = computeDesiredLightLevel();
        if (desired <= 0) {
            removeAllLights();
            return;
        }

        // 1) 淘汰失效记录（灯被搬走 / 位置被别的方块占 / 区块卸载 / 档位被别人改过）。
        //    仍合法的旧位置会被优先沿用，避免每 20 tick 换格子闪灯。
        List<BlockPos> preferred = pruneInvalidSources();

        // 2) 目标位置：主光源 +（满档时）补偿光源
        List<BlockPos> targets = findLightTargets(desired, preferred);

        // 3) 删掉不在目标列表里的旧光源（例如液量降到 12 档后，补偿光要撤掉）。
        //    目标格所在区块没加载时先留着记录，等加载后再校验/清理，避免在未加载区块里留下孤儿光源。
        for (LightSource source : new ArrayList<>(lightSources)) {
            if (!targets.contains(source.pos()) && level.isLoaded(source.pos())) {
                removeSource(source);
            }
        }

        // 4) 补放 / 改档
        for (BlockPos target : targets) {
            LightSource existing = findSource(target);
            if (existing != null) {
                if (existing.level() == desired) continue;
                level.setBlock(target, lightState(desired), 3);
                replaceSource(existing, new LightSource(existing.pos(), desired));
                continue;
            }
            if (!level.isLoaded(target)) continue;
            if (!level.getBlockState(target).isAir()) continue;
            level.setBlock(target, lightState(desired), 3);
            lightSources.add(new LightSource(target.immutable(), desired));
            setChanged();
        }
    }

    /** 清掉所有记录里的光源（熄灭 / 拆除 / 空灯）。 */
    private void removeAllLights() {
        if (lightSources.isEmpty()) return;
        for (LightSource source : new ArrayList<>(lightSources)) {
            removeLightBlock(source);
        }
        lightSources.clear();
        setChanged();
    }

    /**
     * 校验记录，返回仍然合法（还放着我们的 light 方块、且离灯不远）的位置。
     * 失效记录顺手清理：如果那一格仍是「我们放的那颗 light」，把它删掉，避免留下永久孤儿光源。
     */
    private List<BlockPos> pruneInvalidSources() {
        List<BlockPos> valid = new ArrayList<>(lightSources.size());
        for (LightSource source : new ArrayList<>(lightSources)) {
            BlockPos pos = source.pos();
            if (pos.distManhattan(worldPosition) > MAX_LIGHT_DISTANCE) {
                // 灯被活塞/结构方块搬走了：旧光必须清掉，否则会变成永久孤儿光源
                removeLightBlock(source);
                lightSources.remove(source);
                continue;
            }
            if (!level.isLoaded(pos)) {
                // 区块没加载：先留着记录（不能为此强制加载区块，也不能在未加载时丢记录，
                // 否则重载后那颗 light 会变成没人认领的孤儿光源），等区块加载后再校验
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == source.level()) {
                valid.add(pos);
                continue;
            }
            if (state.is(Blocks.LIGHT)) {
                // 档位被别人改过：不认领（绝不删别人的光），记录作废
                lightSources.remove(source);
                continue;
            }
            // 位置变回空气或被别的方块占了：记录作废；如果是空气，findLightTargets 会优先把它放回来
            lightSources.remove(source);
        }
        return valid;
    }

    /**
     * 计算这次要放哪几格：
     * 主光源（最靠火焰侧、向外、不被闷住的空气格）+ 满档补偿光源（把光程再往外推一格）。
     *
     * <p><b>只对「还合法的旧光源位置」保持粘性</b>（#23 同类闪烁）：旧位置既然通过了
     * {@link #pruneInvalidSources()} 的校验（仍是「我们放的那颗 light」），就说明它上一轮已经选过、
     * 没被占，本轮直接沿用即可 —— 不再用「开放度」二次筛选。否则在壁挂/吊挂灯被放进只有一个开口的
     * 墙洞这类「没有开放格」的场景里，会走兜底分支：兜底扫描只看「第一格空气」，而旧格因为我们自己的
     * light 不再是空气，于是每 20 tick 在两个兜底格之间来回搬家，形成 1 次/秒的方块灯闪烁。
     * 选新格（首次放置 / 旧格真的失效）时才用开放度过滤。</p>
     */
    private List<BlockPos> findLightTargets(int desired, List<BlockPos> preferred) {
        List<BlockPos> targets = new ArrayList<>(2);

        // 1) 主光源：优先沿用第一个仍合法的旧位置（已由 pruneInvalidSources 筛过，不再二次判断开放度）
        BlockPos primary = preferred.isEmpty() ? null : preferred.get(0);
        if (primary == null) {
            for (BlockPos pos : primaryCandidates()) {
                if (isUsableLightCell(pos)) {
                    primary = pos;
                    break;
                }
            }
        }
        if (primary == null) {
            // 兜底：哪怕只有一面开口也放（总比只剩 6 级微光强）
            for (BlockPos pos : primaryCandidates()) {
                if (isAirCell(pos)) {
                    primary = pos;
                    break;
                }
            }
        }
        if (primary == null) return targets;
        targets.add(primary);

        // 2) 满油（15 级）：再补 1 个光源，把照亮范围往外推，但不铺光（每盏最多 2 个）。
        //    同样优先沿用另一条合法的旧记录，保证两个光点的格子都不变。
        if (desired >= KeroseneLampLight.LEVEL_HIGH) {
            for (BlockPos pos : preferred) {
                if (!pos.equals(primary)) {
                    targets.add(pos);
                    return targets;
                }
            }
            for (BlockPos pos : secondaryCandidates()) {
                if (!pos.equals(primary) && isUsableLightCell(pos)) {
                    targets.add(pos);
                    return targets;
                }
            }
        }
        return targets;
    }

    /** 主光源候选：朝口前方（火焰处）→ 上方 → 背向 → 水平四邻 */
    private List<BlockPos> primaryCandidates() {
        Direction facing = getBlockState().getValue(KeroseneLampBlock.FACING);
        List<BlockPos> candidates = new ArrayList<>(7);
        candidates.add(worldPosition.relative(facing));
        candidates.add(worldPosition.above());
        candidates.add(worldPosition.relative(facing.getOpposite()));
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            candidates.add(worldPosition.relative(direction));
        }
        return candidates;
    }

    /** 满档补偿光源候选：按放置方向选最能把光「推出去」的相邻/次相邻格 */
    private List<BlockPos> secondaryCandidates() {
        Direction facing = getBlockState().getValue(KeroseneLampBlock.FACING);
        List<BlockPos> candidates = new ArrayList<>(6);
        if (facing == Direction.UP) {
            // 落地/桌面灯：主光在灯上方，补同层邻格，让桌面/地面的照亮范围往外推
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                candidates.add(worldPosition.relative(direction));
            }
            candidates.add(worldPosition.relative(facing, 2));
        } else {
            // 壁挂/吊挂灯：沿朝口方向再外推一格（离灯 2 格），把光程往室内/下方推
            candidates.add(worldPosition.relative(facing, 2));
            candidates.add(worldPosition.relative(facing.getOpposite()));
        }
        return candidates;
    }

    private boolean isAirCell(BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).isAir();
    }

    /** 可放光的「好位置」：空气 + 开放度够（不会被墙洞/柜角闷住）。 */
    private boolean isUsableLightCell(BlockPos pos) {
        return isAirCell(pos) && isOpenEnough(pos);
    }

    /**
     * 开放度：六个邻居里可透光（不遮挡）的格子数。
     * 只留一个开口的墙洞/柜角会让 15 级光只往一个方向漏，观感上「照不远」，所以要 >= 2。
     */
    private boolean isOpenEnough(BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        int passable = 0;
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!level.isLoaded(neighbor)) continue;
            if (!level.getBlockState(neighbor).canOcclude()) {
                passable++;
            }
        }
        return passable >= 2;
    }

    private static BlockState lightState(int level) {
        return Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, level);
    }

    @Nullable
    private LightSource findSource(BlockPos pos) {
        for (LightSource source : lightSources) {
            if (source.pos().equals(pos)) {
                return source;
            }
        }
        return null;
    }

    private void replaceSource(LightSource oldSource, LightSource newSource) {
        lightSources.remove(oldSource);
        lightSources.add(newSource);
        setChanged();
    }

    /** 删除一个我们放的光源（只删「位置 + 等级都对得上」的那颗，不动现场别的光）。 */
    private void removeSource(LightSource source) {
        removeLightBlock(source);
        lightSources.remove(source);
        setChanged();
    }

    private void removeLightBlock(LightSource source) {
        if (!level.isLoaded(source.pos())) return;
        BlockState state = level.getBlockState(source.pos());
        if (state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == source.level()) {
            level.setBlock(source.pos(), Blocks.AIR.defaultBlockState(), 3);
        }
    }

    /** 液量分档：≥1500 → 15，≥1000 → 12，≥500 → 9，>0 → 6，否则 0（不亮） */
    private int computeDesiredLightLevel() {
        if (!getBlockState().getValue(KeroseneLampBlock.LIT)) return KeroseneLampLight.LEVEL_NONE;
        FluidStack fluid = tankInventory.getFluid();
        if (fluid.isEmpty()) return KeroseneLampLight.LEVEL_NONE;
        return KeroseneLampLight.levelForAmount(fluid.getAmount());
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
            removeAllLights();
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

        lightSources.clear();
        if (tag.contains(NBT_LIGHT_POSITIONS)) {
            long[] positions = tag.getLongArray(NBT_LIGHT_POSITIONS);
            int[] levels = tag.getIntArray(NBT_LIGHT_LEVELS);
            int count = Math.min(positions.length, levels.length);
            for (int i = 0; i < count; i++) {
                lightSources.add(new LightSource(BlockPos.of(positions[i]).immutable(), levels[i]));
            }
        } else if (tag.contains(NBT_LIGHT_POS)) {
            // 旧版单光源格式
            lightSources.add(new LightSource(BlockPos.of(tag.getLong(NBT_LIGHT_POS)),
                    tag.getInt(NBT_LIGHT_LEVEL)));
        }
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
        // 记录我们自己放的光源（位置 + 等级），拆除时只删这些格
        if (!lightSources.isEmpty()) {
            long[] positions = new long[lightSources.size()];
            int[] levels = new int[lightSources.size()];
            for (int i = 0; i < lightSources.size(); i++) {
                LightSource source = lightSources.get(i);
                positions[i] = source.pos().asLong();
                levels[i] = source.level();
            }
            tag.putLongArray(NBT_LIGHT_POSITIONS, positions);
            tag.putIntArray(NBT_LIGHT_LEVELS, levels);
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
