package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/**
 * 注射器物品模型的包装器 —— 让"普通 item/generated 模型"走上<b>自定义渲染器</b>分支。
 *
 * <p><b>为什么必须包这一层</b>（{@code docs/syringe-fluid.md} §1.3 坑 ②）：
 * {@code ItemRenderer#render} 只有在 {@code model.isCustomRenderer() == true} 时才会调用
 * {@code IClientItemExtensions#getCustomRenderer().renderByItem(...)}；普通 {@code item/generated}
 * 烘出来的是 {@code SimpleBakedModel}，{@code isCustomRenderer()} 恒为 {@code false}，
 * 于是 {@link SyringeRenderer} 会变成<b>永远不会被执行的死代码</b>
 * （本项目的 {@code GasCollectorRenderer} 就是这么躺着的，不要照抄它）。</p>
 *
 * <p><b>为什么必须重写 {@link #applyTransform}</b>：
 * {@code ClientHooks#handleCameraTransforms(poseStack, model, ctx, leftHand)} 的实现是
 * {@code model = model.applyTransform(ctx, poseStack, leftHand); return model;}，
 * {@code ItemRenderer#render} 拿这个返回值继续渲染。而 {@link BakedModelWrapper} 的默认实现是
 * {@code return originalModel.applyTransform(...)} —— 返回的是<b>脱掉包装</b>的原模型，
 * {@code isCustomRenderer()} 又变回 false，渲染器照样不会被调用。
 * 所以这里先让 super 把显示变换写进 pose（它的副作用才是我们要的），再 {@code return this}。
 * Create 的 {@code CustomRenderedItemModel} 也是同款写法。</p>
 *
 * @see SyringeRenderer
 * @see <a href="file:../../../../../../docs/syringe-fluid.md">docs/syringe-fluid.md §8.2</a>
 */
public class SyringeItemModel extends BakedModelWrapper<BakedModel> {

    public SyringeItemModel(BakedModel originalModel) {
        super(originalModel);
    }

    /** 无条件为 true —— 这就是 {@code getCustomRenderer()} 的开关。 */
    @Override
    public boolean isCustomRenderer() {
        return true;
    }

    /**
     * 把显示变换应用进 pose（GUI / 手持 / 掉落 / 展示框…各不相同），
     * 但<b>返回包装后的自己</b>，别让 {@code isCustomRenderer()} 的标志在脱壳时丢掉。
     */
    @Override
    public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack pose, boolean leftHand) {
        super.applyTransform(ctx, pose, leftHand);   // 只用副作用（写 pose），返回的原模型丢掉
        return this;
    }

    /**
     * 真正带 quad 的基础模型（开窗的筒身）。
     * {@link SyringeRenderer#renderByItem} 靠它把筒身画出来 —— 不能直接把包装器丢给
     * {@code ItemRenderer#renderModelLists} 之外的东西，也不该递归回到自定义渲染分支。
     */
    public BakedModel getOriginalModel() {
        return this.originalModel;
    }
}
