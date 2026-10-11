package com.zhushi.synthesis;

import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.FlowingFluid;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 自定义液体桶——延迟解析流体引用，避免注册顺序导致的 null 问题。
 *
 * <p>在 NeoForge 1.21.1 中，BucketItem 的构造器直接存储流体引用，
 * 如果注册顺序稍有偏差，流体可能尚未注册完成。
 * 本类通过 Supplier 延迟获取并验证流体，确保在任何时候都能拿到正确的实例。</p>
 *
 * <p><b>关键设计决策</b>：不覆盖 {@link #useOn} 和 {@link #emptyContents}，
 * 让父类 {@link BucketItem} 处理所有交互逻辑（包括 NeoForge 补丁的
 * {@code IFluidHandler} 能力交互）。这样 Create 的 Fluid Tank 等方块
 * 可以通过能力系统正确接收桶中的流体。</p>
 *
 * <p>这样就无需再手动处理右击 {@code LiquidBlockContainer}、
 * 世界放置、替换空桶、播放声音等逻辑——父类都已实现。</p>
 */
public class CrudeOilBucketItem extends BucketItem {

    public CrudeOilBucketItem(Supplier<? extends FlowingFluid> fluidSupplier, Item.Properties properties) {
        super(Objects.requireNonNull(fluidSupplier.get(),
                "Fluid supplier returned null — registration order may be incorrect. "
                        + "Ensure fluids are registered before items."), properties);
    }
}
