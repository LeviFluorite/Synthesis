package com.zhushi.synthesis.content.detection.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zhushi.synthesis.content.detection.spectrometer.NmrSpectrometerBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * 氢谱仪（核磁共振）方块实体渲染器 —— 背面（{@code FACING} 的反面）凹槽里的 Create 传动杆。
 *
 * <p>与质谱仪完全同款：几何 / 变换全部在 {@link AbstractSpectrometerRenderer}，
 * 机壳与 socket 凹槽由方块模型 {@code synthesis:block/nmr_spectrometer} 提供，
 * 本类只负责画那根会转的 {@code create:block/shaft}
 * （12px 压缩 + 2px 外推后轴端面与方块边界齐平）。</p>
 */
public class NmrSpectrometerRenderer extends AbstractSpectrometerRenderer<NmrSpectrometerBlockEntity> {

    public NmrSpectrometerRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(NmrSpectrometerBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        renderFacingShaft(be, poseStack, bufferSource, light);
    }
}
