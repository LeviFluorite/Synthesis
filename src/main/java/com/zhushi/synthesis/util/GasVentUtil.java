package com.zhushi.synthesis.util;

import com.zhushi.synthesis.BaseFluidType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;

/**
 * #31 气体「排到空气直接消散」的通用判定与表现。
 *
 * <p><b>背景</b>：本模组的气体（{@link BaseFluidType} 第 5 参 {@code gaseous = true} 的那些）
 * 仍然保留着 {@code LiquidBlock} 与桶——桶倒出时必须能放下一格气体方块。但 Create 的
 * 「开口管道（{@code OpenEndedPipe}）＋机械泵」是一条会把流体<b>倒进世界</b>的通道：
 * 泵把流体压到管口，{@code OpenEndedPipe.provideFluidToSpace(...)} 最后会执行
 * {@code world.setBlock(pos, fluid.defaultFluidState().createLegacyBlock(), 3)}，
 * 于是气体就在管口变成了一格流体方块（还会像水一样蔓延）。
 *
 * <p>本类只提供三件事：识别本模组的气体、判断目标格是否是「能消散进空气」的空位、
 * 以及播一下嘶声 + 白雾。真正的拦截点在
 * {@code com.zhushi.synthesis.mixin.OpenEndedPipeGasVentMixin} /
 * {@code com.zhushi.synthesis.mixin.FluidFillingGasVentMixin}。
 */
public final class GasVentUtil {

    private GasVentUtil() {
    }

    /**
     * 是否是「本模组注册的气体」。
     *
     * <p>刻意不用 {@code FluidType.isLighterThanAir()}：那个标志对其它模组的流体也可能为 true，
     * 而这里只想处理自己注册的 15 种气体，避免影响 Create / 其它 Addon 的流体行为。</p>
     */
    public static boolean isGaseous(Fluid fluid) {
        return fluid != null && fluid.getFluidType() instanceof BaseFluidType type && type.isGaseousFluid();
    }

    /**
     * 目标格是否是一格气体可以「直接消散」的空位：
     * 已加载、可被替换（空气/草丛等）、没有水化属性、且当前没有任何流体。
     *
     * <p>不满足时返回 {@code false}，让 Create 原逻辑接管（例如把气体排进水里时该触发流体反应，
     * 或目标被方块堵住时管口本来就不能输出）。</p>
     */
    public static boolean canDissipateInto(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            return false;
        }
        if (!state.canBeReplaced()) {
            return false;
        }
        return state.getFluidState().isEmpty();
    }

    /**
     * 气体排放表现：低概率的一声短促「嘶」+ 一小团白雾。
     *
     * <p>只在服务端调用（{@link ServerLevel#sendParticles} 负责广播给周围玩家）；
     * 概率节流是为了避免泵每 tick 都灌一次时音效刷屏。</p>
     */
    public static void playVentEffects(Level level, BlockPos pos, Fluid fluid) {
        if (!(level instanceof ServerLevel serverLevel) || pos == null || !level.isLoaded(pos)) {
            return;
        }
        RandomSource random = level.getRandom();
        if (random.nextFloat() < 0.2F) {
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS,
                    0.25F, 1.6F + random.nextFloat() * 0.8F);
        }
        if (random.nextFloat() < 0.5F) {
            double x = pos.getX() + 0.5D;
            double y = pos.getY() + 0.5D;
            double z = pos.getZ() + 0.5D;
            serverLevel.sendParticles(ParticleTypes.CLOUD,
                    x, y, z,
                    2,
                    0.2D, 0.15D, 0.2D,
                    0.02D);
        }
    }
}
