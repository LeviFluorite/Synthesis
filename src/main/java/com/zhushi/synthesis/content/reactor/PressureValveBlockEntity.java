package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisConfig;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 加压阀方块实体（反应器 v3 / 企划 §4.1）—— 反应结构<b>唯一的转速入口</b>。
 *
 * <p>反应器方块 v3 起去轴（{@code ReactorBlock#hasShaftTowards} 恒 false），传动轴只能插在
 * 外挂的加压阀上。本类把自己所在动能网络的转速<b>上报</b>给 6 邻格里找到的 controller
 * （两类目标都支持）：
 * <ul>
 *   <li><b>实验室反应器</b>：{@link ReactorBlockEntity} 的 controller 维护
 *       {@code Map<BlockPos, Float> valveSpeeds}；</li>
 *   <li><b>工业反应釜</b>：相邻 Create 流体储罐的 controller 上挂的
 *       {@link ReactorData} 维护同样的转速表（见 {@link #reportSpeed(float)}）。</li>
 * </ul>
 * controller 取表里的绝对值最大者作为结构速度。
 *
 * <p>上报时机（与企划 §4.1 一致）：
 * <ul>
 *   <li>每 {@value #REPORT_INTERVAL} tick 一次（网络转速可能由远处动力源改变，本块
 *       {@code onSpeedChanged} 不一定被调用，所以要周期性兜底）</li>
 *   <li>转速变化（{@link #onSpeedChanged(float)} 置脏，下一 tick 立刻上报）</li>
 *   <li>方块被拆除（{@link PressureValveBlock#onRemove} 调 {@link #reportRemoved()} 删除记录）</li>
 * </ul>
 *
 * <p>为什么要把「已上报过的 controller」记下来：结构重成形 / 反应器被拆后，阀可能不再贴着
 * 原来的 controller。下一个上报周期里把「上次报过、这次不再相邻」的 controller 上的记录删掉，
 * 避免控制器侧残留旧转速（controller 的 {@code pruneValveSpeeds} 是第二道保险）。
 */
public class PressureValveBlockEntity extends KineticBlockEntity {

    /** 周期上报间隔（tick）：企划 §4.1 规定 10 tick。 */
    private static final int REPORT_INTERVAL = 10;

    /** 上一次上报的转速（NaN = 尚未上报，第一个 tick 一定上报）。 */
    private float lastReportedSpeed = Float.NaN;

    /** 本阀当前贴着的反应器 controller 坐标（下一次上报时用于清理失效记录）。 */
    private final Set<BlockPos> reportedControllers = new HashSet<>();

    /**
     * 本阀当前贴着的<b>工业反应釜储罐 controller</b> 坐标（与 {@link #reportedControllers} 分开记，
     * 因为实验室反应器的清理走 {@link ReactorBlockEntity#removeValveSpeed}，
     * 工业反应釜走 {@link ReactorData#removeValveSpeed}）。
     */
    private final Set<BlockPos> reportedTankControllers = new HashSet<>();

    /** 转速变化 / 结构变化的「立刻上报」标记。 */
    private boolean reportDirty = true;

    public PressureValveBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.PRESSURE_VALVE.get(), pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

    /**
     * 应力入口（s4b）。
     *
     * <p>反应器 v3 去轴后，{@link ReactorBlock} 已不在任何动能网络里（{@code hasShaftTowards} 恒 false），
     * 它自己的 {@code calculateStressApplied()} 不再被任何网络统计；转速只能经加压阀进入结构。
     * 如果阀也不报应力，就等于「结构白吃转速、不付应力代价」。
     *
     * <p>这里返回与反应器相同的应力值（默认 {@code SynthesisConfig.REACTOR_STRESS} = 8，
     * 与改动前的反应器应力一致），让阀在「把转速送进结构」的同时，把反应器结构的应力代价
     * 记到供能的动能网络上（阀有轴面，本身就在网络里，Create 的动能网络会自动累计本值）。
     */
    @Override
    public float calculateStressApplied() {
        return SynthesisConfig.REACTOR_STRESS.get().floatValue();
    }

    // ========== tick 与上报 ==========

    @Override
    public void tick() {
        super.tick();
        if (!hasLevel() || level.isClientSide) return;
        if (reportDirty
                || level.getGameTime() % REPORT_INTERVAL == 0
                || getSpeed() != lastReportedSpeed) {
            reportSpeed(getSpeed());
        }
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        // 转速变了：下一 tick 立刻上报，不用等 10 tick 的周期
        reportDirty = true;
    }

    /**
     * 把自己的转速上报给 6 邻格里找到的<b>反应结构 controller</b>。
     *
     * <p>两类目标：
     * <ul>
     *   <li><b>实验室反应器</b>（{@link ReactorBlockEntity}，单方块 / 旧多方块）：保持现有行为不变；</li>
     *   <li><b>工业反应釜</b>（Create 储罐 + {@link ReactorData}）：相邻任意一格储罐 → controller →
     *       {@link ReactorData#reportValveSpeed}。阀贴在外壁的哪一格都一样生效。</li>
     * </ul>
     *
     * <p>0 也会照常上报（含义是「阀还在、只是没转」，控制器侧保留一条 0 值记录）；
     * 阀被拆走时才由 {@link #reportRemoved()} 删除记录。
     *
     * <p>只服务端执行：客户端没有权威转速，上报只会污染数据。
     */
    public void reportSpeed(float speed) {
        reportDirty = false;
        lastReportedSpeed = speed;
        if (level == null || level.isClientSide) return;

        Set<BlockPos> currentReactors = new HashSet<>();
        Set<BlockPos> currentTanks = new HashSet<>();
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(direction);
            if (!level.isLoaded(neighborPos)) continue;

            // ① 实验室反应器：保持原有行为
            if (level.getBlockEntity(neighborPos) instanceof ReactorBlockEntity reactor) {
                ReactorBlockEntity controller = reactor.getControllerBE();
                if (controller != null && controller.isController()) {
                    controller.reportValveSpeed(worldPosition, speed);
                    currentReactors.add(controller.getBlockPos());
                }
            }

            // ② 工业反应釜：相邻 Create 储罐（任意一格 / 任意一面）→ controller 的 ReactorData
            ReactorData data = reactorDataOf(level, neighborPos);
            if (data != null && data.isActive()) {
                data.reportValveSpeed(worldPosition, speed);
                FluidTankBlockEntity tankController = tankControllerAt(level, neighborPos);
                if (tankController != null) currentTanks.add(tankController.getBlockPos());
            }
        }

        // 上次报过、这次不再相邻的 controller：删掉本阀在它那儿的记录
        // （结构重成形 / 阀被挪到别的面上的情况）
        for (BlockPos previous : reportedControllers) {
            if (currentReactors.contains(previous)) continue;
            if (!level.isLoaded(previous)) continue;
            if (level.getBlockEntity(previous) instanceof ReactorBlockEntity reactor && reactor.isController()) {
                reactor.removeValveSpeed(worldPosition);
            }
        }
        reportedControllers.clear();
        reportedControllers.addAll(currentReactors);

        for (BlockPos previous : reportedTankControllers) {
            if (currentTanks.contains(previous)) continue;
            if (!level.isLoaded(previous)) continue;
            ReactorData data = reactorDataOf(level, previous);
            if (data != null && data.isActive()) data.removeValveSpeed(worldPosition);
        }
        reportedTankControllers.clear();
        reportedTankControllers.addAll(currentTanks);
    }

    /**
     * 本阀是否（还）贴着给定结构的 controller —— 控制器 tick 里清理残表用。
     *
     * <p>阀的 chunk 已加载但 6 邻格都没有「controller 指向给定控制器」的反应器时，说明阀已经
     * 不在该结构外壁上了（结构被拆小 / 阀被挪走 / 控制器换了），残表可以删。
     */
    public boolean isAttachedTo(ReactorBlockEntity controller) {
        if (level == null || controller == null) return false;
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(direction);
            if (!level.isLoaded(neighborPos)) continue;
            if (level.getBlockEntity(neighborPos) instanceof ReactorBlockEntity reactor
                    && reactor.getControllerBE() == controller) {
                return true;
            }
        }
        return false;
    }

    /**
     * 工业反应釜版「是否还贴着该结构」：本阀 6 邻格里任一格储罐的 controller 是给定储罐就返回 true。
     * 由 {@link ReactorData#pruneValveSpeeds} 清理残表时调用（与实验室版同构，只是目标换成了储罐）。
     */
    public boolean isAttachedTo(FluidTankBlockEntity tankController) {
        if (level == null || tankController == null) return false;
        BlockPos controllerPos = tankController.getBlockPos();
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(direction);
            if (!level.isLoaded(neighborPos)) continue;
            if (level.getBlockEntity(neighborPos) instanceof FluidTankBlockEntity tank) {
                FluidTankBlockEntity controller = tank.getControllerBE();
                if (controller != null && controllerPos.equals(controller.getBlockPos())) return true;
            }
        }
        return false;
    }

    /** 某格储罐 controller 上挂的工业反应数据（普通储罐 / 未激活 → null）。 */
    @Nullable
    private static ReactorData reactorDataOf(Level level, BlockPos tankPos) {
        if (!(level.getBlockEntity(tankPos) instanceof FluidTankBlockEntity tank)) return null;
        FluidTankBlockEntity controller = tank.getControllerBE();
        if (controller == null) return null;
        if (!(controller instanceof ReactorDataHolder holder)) return null;
        return holder.synthesis$getReactorData();
    }

    /** 某格储罐所属结构的 controller（不是储罐 / 控制器缺失 → null）。 */
    @Nullable
    private static FluidTankBlockEntity tankControllerAt(Level level, BlockPos tankPos) {
        if (!(level.getBlockEntity(tankPos) instanceof FluidTankBlockEntity tank)) return null;
        FluidTankBlockEntity controller = tank.getControllerBE();
        return controller != null && controller.isController() ? controller : null;
    }

    /**
     * 拆除前调用：把本阀在所有相邻 / 曾上报过的 controller 上的记录<b>删掉</b>
     * （{@link PressureValveBlock#onRemove} 调用）。
     *
     * <p>注意是「删记录」而不是「报 0」：0 表示阀还在但没转；拆掉后应该表现为「没有阀」，
     * 这样护目镜才会提示「缺少加压阀」、结构速度立刻回落到 0。
     */
    public void reportRemoved() {
        reportDirty = false;
        lastReportedSpeed = 0f;
        if (level == null || level.isClientSide) return;
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(direction);
            if (!level.isLoaded(neighborPos)) continue;
            if (level.getBlockEntity(neighborPos) instanceof ReactorBlockEntity reactor) {
                ReactorBlockEntity controller = reactor.getControllerBE();
                if (controller != null && controller.isController()) {
                    controller.removeValveSpeed(worldPosition);
                }
            }
            ReactorData data = reactorDataOf(level, neighborPos);
            if (data != null && data.isActive()) {
                data.removeValveSpeed(worldPosition);
            }
        }
        for (BlockPos previous : reportedControllers) {
            if (!level.isLoaded(previous)) continue;
            if (level.getBlockEntity(previous) instanceof ReactorBlockEntity reactor && reactor.isController()) {
                reactor.removeValveSpeed(worldPosition);
            }
        }
        reportedControllers.clear();
        for (BlockPos previous : reportedTankControllers) {
            if (!level.isLoaded(previous)) continue;
            ReactorData data = reactorDataOf(level, previous);
            if (data != null && data.isActive()) data.removeValveSpeed(worldPosition);
        }
        reportedTankControllers.clear();
    }
}
