package com.zhushi.synthesis.content.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 加压阀传动杆渲染器 —— 机壳 + 法兰由方块模型（{@code pressure_valve.json}）提供，
 * <b>传动杆由本渲染器动态绘制</b>：按 {@code FACING} 方向摆一根 Create 官方 shaft 模型，
 * 再用 Create 标准动能旋转（{@code standardKineticRotationTransform}）让它随
 * <b>阀所在动能网络的转速</b>旋转。
 *
 * <p>位置：轴长 1 格，沿朝外方向平移 {@value #PROTRUSION_PX}px —— 4px 伸出机壳（与旧版
 * 写死的静态轴视觉一致），其余 12px 埋进机壳内部（机壳是不透明六面体，埋进去的部分看不见）。
 *
 * <p>为什么轴不从模型里画：方块模型里的元素是静态几何，没法跟着转速转；不透明机壳也会
 * 把模型里内置的轴完全挡住。所以模型只留机壳 + 法兰，轴交给 BlockEntityRenderer
 * （与 Create 自己的 {@code ShaftRenderer} 完全同源：{@code shaft(axis)} + 标准旋转）。
 *
 * <p>旋转轴 = {@code FACING} 的轴（{@link PressureValveBlock#getRotationAxis}），转速 =
 * {@code KineticBlockEntity#getSpeed()}（客户端已同步的网络转速）。没有转速 = 静止。
 */
public class PressureValveRenderer extends KineticBlockEntityRenderer<PressureValveBlockEntity> {

    /** 轴伸出机壳的长度（px）：与旧版静态轴元素 {@code from [6,6,-4] to [10,10,0]} 一致。 */
    private static final int PROTRUSION_PX = 4;

    /** 同上，换算成格（pose 平移单位是格）。 */
    private static final float PROTRUSION = PROTRUSION_PX / 16f;

    public PressureValveRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(PressureValveBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PressureValveBlock)) return;

        Direction facing = state.getValue(PressureValveBlock.FACING);
        // Create 官方轴模型（axis 按法兰朝向；侧面 create:block/axis、端面 create:block/axis_top）
        BlockState shaftState = shaft(facing.getAxis());
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // Create 标准动能旋转变换：绕 FACING 轴、按阀门自身网络转速（RPM）旋转
        standardKineticRotationTransform(shaftBuffer, be, light);

        poseStack.pushPose();
        // 沿朝外方向平移 4px：轴伸出一段，其余埋进机壳
        poseStack.translate(facing.getStepX() * PROTRUSION,
                facing.getStepY() * PROTRUSION,
                facing.getStepZ() * PROTRUSION);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
