package com.zhushi.synthesis.content.kerosene_lamp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlock;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 煤油灯的油量渲染（#21：玻璃容器内容物）。
 *
 * <p>灯身中段是一圈半透明的玻璃筒（模型元素 {@code glass}：x/z 4.81..11.19 px、y 3.81..10.19 px，
 * 贴图 {@code kerosene_lamp.png} 的透明像素会被 cutout 丢掉），本渲染器把 {@code tankInventory}
 * 里的煤油按液面高度画在玻璃筒<b>内部</b>：x/z 5.2..10.8 px（比玻璃内缩约 0.4px，不会穿出玻璃），
 * 底面 y 3.95 px，满油（2000 mB）液面到 y 10.05 px —— 正好在玻璃筒顶边以下一点点。</p>
 *
 * <p><b>必须跟随方块模型的朝向</b>：灯的 blockstate 按 {@code FACING} 给模型套了 x/y 旋转
 * （落地/桌面朝上、吊挂朝下、壁挂四个水平方向），玻璃筒会随模型一起转。而 BER 的 PoseStack
 * 是「方块局部坐标、未套模型旋转」的，所以这里按 blockstate 的同一套旋转先把坐标系转到模型空间，
 * 再画液体 —— 否则壁挂灯的油会画在方块外/墙里。</p>
 *
 * <p>旋转值逐条照抄 {@code blockstates/kerosene_lamp.json} 的 variant 的 {@code x}/{@code y}，
 * 并与 Minecraft {@code BlockModelRotation} 的合成顺序一致（JOML {@code rotateYXZ} ⇒ 先绕 X、再绕 Y，
 * 绕方块中心 0.5,0.5,0.5 旋转）。</p>
 *
 * <p>每帧实时读 {@link KeroseneLampBlockEntity#tankInventory}：灯点燃时服务端每秒消耗 1 mB
 * 并同步液量，这里不缓存，液面会随消耗平滑下降。空灯直接跳过（不提交任何顶点）。</p>
 */
public class KeroseneLampContentsRenderer implements BlockEntityRenderer<KeroseneLampBlockEntity> {

    /** 玻璃筒内腔：x/z 5.2..10.8 px、底面 3.95 px、满油液面 10.05 px（模型坐标 / 16）。 */
    private static final float INSIDE_MIN_XZ = 5.2f / 16f;
    private static final float INSIDE_MAX_XZ = 10.8f / 16f;
    private static final float INSIDE_BOTTOM = 3.95f / 16f;
    private static final float INSIDE_HEIGHT = 6.1f / 16f;

    public KeroseneLampContentsRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(KeroseneLampBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        FluidStack fluid = be.tankInventory.getFluid();
        FluidLayer layer = GlassContentsRenderer.layer(fluid, fluid.getAmount(),
                be.tankInventory.getCapacity());
        if (layer == null) {
            return;
        }

        BlockState state = be.getBlockState();
        Direction facing = state.getValue(KeroseneLampBlock.FACING);

        pose.pushPose();
        // 与 blockstate 的模型旋转一致：绕方块中心，先绕 Y、再绕 X（顶点侧等效于先 X 后 Y）
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yDegrees(facing)));
        pose.mulPose(Axis.XP.rotationDegrees(xDegrees(facing)));
        pose.translate(-0.5, -0.5, -0.5);

        GlassContentsRenderer.renderFluidLayers(pose, buffer, packedLight,
                INSIDE_MIN_XZ, INSIDE_BOTTOM, INSIDE_MIN_XZ,
                INSIDE_MAX_XZ, INSIDE_BOTTOM + INSIDE_HEIGHT, INSIDE_MAX_XZ,
                List.of(layer));

        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(KeroseneLampBlockEntity be) {
        return false;
    }

    /** blockstate variant 的 {@code x}（见 kerosene_lamp.json）。 */
    private static int xDegrees(Direction facing) {
        return switch (facing) {
            case UP -> 0;
            case DOWN -> 180;
            default -> 90;
        };
    }

    /** blockstate variant 的 {@code y}（见 kerosene_lamp.json）。 */
    private static int yDegrees(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }
}
