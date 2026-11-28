package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/**
 * 通用「自定义物品渲染」包装器 —— 把普通烘出来的物品模型变成
 * {@code isCustomRenderer() == true}，让 {@link net.minecraft.client.renderer.entity.ItemRenderer}
 * 走 {@code IClientItemExtensions#getCustomRenderer().renderByItem(...)} 分支。
 *
 * <p>与注射器的 {@link SyringeItemModel} 是同一套机制（那边有详细的坑位说明），
 * 这里抽成通用类给样品瓶 / 圆底烧瓶 / 烧杯共用：</p>
 * <ul>
 *   <li>不包装 → {@code SimpleBakedModel#isCustomRenderer()} 恒 false，渲染器永远不执行；</li>
 *   <li>{@link #applyTransform} 必须返回 {@code this}，否则包装在写显示变换时被脱壳；</li>
 *   <li>{@link #getOriginalModel()} 给渲染器画真实几何用。</li>
 * </ul>
 */
public class FluidItemModel extends BakedModelWrapper<BakedModel> {

    public FluidItemModel(BakedModel originalModel) {
        super(originalModel);
    }

    @Override
    public boolean isCustomRenderer() {
        return true;
    }

    @Override
    public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack pose, boolean leftHand) {
        super.applyTransform(ctx, pose, leftHand);   // 只用副作用（把显示变换写进 pose）
        return this;                                 // 返回包装后的自己，别把 customRenderer 标志丢掉
    }

    public BakedModel getOriginalModel() {
        return this.originalModel;
    }
}
