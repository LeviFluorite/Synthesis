package com.zhushi.synthesis.content.kerosene_lamp;

import com.zhushi.synthesis.CrudeOilBucketItem;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;

import java.util.function.Supplier;

/**
 * 煤油桶——专门适配煤油灯的交互。
 *
 * <p>NeoForge 1.21 给 {@link net.minecraft.world.item.BucketItem#useOn} 打了补丁，
 * 右键方块时会自动检测 {@code IFluidHandler} 能力并直接交互。这会导致：
 * <ol>
 *   <li>煤油桶被能力系统消耗</li>
 *   <li>NeoForge 的桶处理逻辑可能不返还空桶</li>
 *   <li>{@link KeroseneLampBlock#useItemOn} 永远不会触发</li>
 * </ol>
 *
 * <p>本类右键煤油灯时直接返回 {@link InteractionResult#PASS}，
 * 将交互完全交给灯的 {@code useItemOn} 处理（那里正确实现了返还空桶）。
 * 右键其他方块时回退到父类行为（放置流体或与流体能力交互）。
 */
public class KeroseneBucketItem extends CrudeOilBucketItem {

    public KeroseneBucketItem(Supplier<? extends FlowingFluid> fluidSupplier, Item.Properties properties) {
        super(fluidSupplier, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockState state = context.getLevel().getBlockState(context.getClickedPos());
        // 右键煤油灯 → 交给灯的 useItemOn 处理（正确返还空桶）
        if (state.is(SynthesisBlocks.KEROSENE_LAMP.get())) {
            return InteractionResult.PASS;
        }
        // 其他情况 → 父类行为（放置流体或 IFluidHandler 能力交互）
        return super.useOn(context);
    }
}
