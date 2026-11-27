package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankRenderer;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 工业反应釜外壳渲染器 —— <b>纯客户端</b>给「就地激活的 Create 流体储罐」加一层银灰工业外壳，
 * 不改方块、不改机制（储罐保持 Create 原样：连续纹理 / 窗户 / 流体能力全部原生）。
 *
 * <p><b>为什么这么做</b>（1.0.83 用户反馈「工业反应釜材质换银灰/工业风」）：工业反应釜的实现是
 * 「Create 储罐 + 挂 {@link ReactorData}」，储罐本身还是 {@code create:fluid_tank}，
 * 没有自己的方块模型可以换贴图。唯一「只影响工业反应釜、不改 Create 原贴图」的办法就是
 * 在客户端给储罐的 BE 渲染器加一层<b>仅对已激活结构生效</b>的外壳。</p>
 *
 * <p><b>怎么做到不破坏原生外观</b>：</p>
 * <ol>
 *   <li>本类<b>代理</b> Create 原生 {@link FluidTankRenderer}：先调用它渲染，
 *       液面 / 燃烧室火焰 / 窗户全部原样；未激活的普通储罐走到这里就结束，<b>零变化</b>。</li>
 *   <li>只有 controller（或结构里任意一格）发现 {@link ReactorData} 已激活时，才叠加外壳。</li>
 *   <li>外壳模型是 Create 官方储罐模型的复制品（{@code synthesis:block/industrial_tank/*}），
 *       <b>删掉了所有 "Window" 玻璃面</b>、钢制部件换成银灰贴图 —— 所以窗户区域完全透明，
 *       液面和窗户照旧透出来，只是四周钢壳变成银灰。</li>
 *   <li>外壳整体放大 {@value #OUTSET} 倍（约 0.05px），避免和 Create 原模型共面 z-fighting。</li>
 * </ol>
 *
 * <p><b>注册方式</b>：{@code SynthesisClientEvents#onRegisterRenderers} 里用 Create 的
 * {@code AllBlockEntityTypes.FLUID_TANK} 覆盖注册本渲染器（NeoForge 的渲染器表是普通 Map put，
 * 后注册者生效；本模组依赖 Create，监听器注册顺序在后 → 能稳定覆盖）。
 * 如果哪天 Create 换了注册方式导致顺序反过来，表现是「外壳不显示」而不是崩溃。</p>
 */
public class IndustrialTankShellRenderer implements BlockEntityRenderer<FluidTankBlockEntity> {

    /** 外壳相对原储罐模型的放大比：外扩约 0.05px，足以避免 z-fighting 又看不出来 */
    private static final float OUTSET = 1.006f;

    private final FluidTankRenderer delegate;

    public IndustrialTankShellRenderer(BlockEntityRendererProvider.Context context) {
        this.delegate = new FluidTankRenderer(context);
    }

    @Override
    public void render(FluidTankBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int light, int overlay) {
        // ① Create 原生渲染（液面 / 火焰 / 窗户）—— 普通储罐到此结束，行为与不装本模组完全一致
        delegate.render(be, partialTick, poseStack, bufferSource, light, overlay);

        if (!isActiveIndustrialReactor(be)) return;

        // ② 已激活的工业反应釜：叠加银灰工业外壳
        BlockState shellState = shellStateFor(be.getBlockState());
        if (shellState == null) return;

        SuperByteBuffer shell = CachedBuffers.block(shellState);
        shell.light(light);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutout());

        poseStack.pushPose();
        // 绕方块中心外扩：外壳面稍微探出原模型，避免共面闪烁
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.scale(OUTSET, OUTSET, OUTSET);
        poseStack.translate(-0.5, -0.5, -0.5);
        shell.renderInto(poseStack, consumer);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(FluidTankBlockEntity be) {
        return delegate.shouldRenderOffScreen(be);
    }

    /**
     * 整座储罐结构里任意一格都算：拿 controller 上的 {@link ReactorData}，
     * 激活状态由同步包下发到客户端（{@code FluidTankBlockEntityMixin#read} 的 clientPacket 分支），
     * 所以客户端渲染端能直接判断。
     */
    private static boolean isActiveIndustrialReactor(FluidTankBlockEntity be) {
        if (!be.hasLevel()) return false;
        FluidTankBlockEntity controller = be.getControllerBE();
        if (controller == null) return false;
        if (!(controller instanceof ReactorDataHolder holder)) return false;
        ReactorData data = holder.synthesis$getReactorData();
        return data != null && data.isActive();
    }

    /**
     * 把 Create 储罐的 {@code bottom/top/shape} 镜像到 {@code synthesis:reactor_tank} 的同名属性上
     * —— 该方块的 blockstate 已指向本模组新增的银灰外壳模型（见 {@code blockstates/reactor_tank.json}）。
     */
    private static BlockState shellStateFor(BlockState tank) {
        if (!(tank.getBlock() instanceof FluidTankBlock)) return null;
        if (!(tank.hasProperty(FluidTankBlock.BOTTOM)
                && tank.hasProperty(FluidTankBlock.TOP)
                && tank.hasProperty(FluidTankBlock.SHAPE))) {
            return null;
        }
        return SynthesisBlocks.REACTOR_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.BOTTOM, tank.getValue(FluidTankBlock.BOTTOM))
                .setValue(SynthesisTankBlock.TOP, tank.getValue(FluidTankBlock.TOP))
                .setValue(SynthesisTankBlock.SHAPE, tank.getValue(FluidTankBlock.SHAPE));
    }
}
