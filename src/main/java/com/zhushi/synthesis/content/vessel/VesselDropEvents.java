package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 破坏圆底烧瓶 / 烧杯方块时把<b>每一只</b>容器的内容写进各自的掉落物（#13 需求 7 / #33 多容器）。
 *
 * <p>战利品表只会掉 1 个方块物品，而一格现在最多 4 只容器，所以这里<b>整个接管掉落</b>：
 * 清空原掉落，按座位逐个生成 {@link ItemEntity}，每只都带三份内容：</p>
 * <ol>
 *   <li>数据组件 {@code synthesis:vessel_fluid}（物品形态的权威流体，管道 / 注液机直接用）；</li>
 *   <li>{@code CUSTOM_DATA}：{@code TankContent} / {@code FluidStack} / {@code Inventory}，
 *       与煤油灯、集气瓶同一套键，NBT 工具 / 战利品表也能读；</li>
 *   <li>{@code BLOCK_ENTITY_DATA}（{@link net.minecraft.world.item.BlockItem#setBlockEntityData}）：
 *       原版 BlockItem 放置时直接 {@code loadWithComponents}，是放置的主路径。</li>
 * </ol>
 *
 * <p>爆炸破坏也走 {@code Block.dropResources}，同样会触发本事件。</p>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class VesselDropEvents {

    private VesselDropEvents() {
    }

    @SubscribeEvent
    public static void onBlockDrops(BlockDropsEvent event) {
        BlockEntity blockEntity = event.getBlockEntity();
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel) || vessel.seatCount() == 0) {
            return;
        }
        List<ItemEntity> drops = new ArrayList<>(vessel.seatCount());
        double x = event.getPos().getX() + 0.5;
        double y = event.getPos().getY() + 0.5;
        double z = event.getPos().getZ() + 0.5;
        for (VesselSeat seat : vessel.seats()) {
            ItemStack stack = vessel.buildVesselItem(seat);
            if (stack.isEmpty()) {
                continue;
            }
            ItemEntity drop = new ItemEntity(event.getLevel(), x, y, z, stack);
            drop.setDefaultPickUpDelay();
            drops.add(drop);
        }
        // 整个接管：默认战利品表只给 1 个空容器，会少掉其余的
        List<ItemEntity> original = event.getDrops();
        original.clear();
        original.addAll(drops);
    }
}
