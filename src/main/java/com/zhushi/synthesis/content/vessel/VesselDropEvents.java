package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

/**
 * 破坏圆底烧瓶 / 烧杯时把方块内容写进掉落物（#13 需求 7）。
 *
 * <p><b>为什么不用纯战利品表</b>：{@code copy_custom_data} 只能写 {@code CUSTOM_DATA}，
 * 而原版放置只认 {@code BLOCK_ENTITY_DATA}。这里在 {@link BlockDropsEvent}（掉落物已算好、尚未进世界）
 * 阶段把同一份内容写进三处，任意一条路径都能还原：</p>
 * <ol>
 *   <li>数据组件 {@code synthesis:vessel_fluid}（物品形态的权威流体，管道 / 注液机直接用）；</li>
 *   <li>{@code CUSTOM_DATA}：{@code TankContent} / {@code FluidStack} / {@code Inventory}，
 *       与煤油灯、集气瓶同一套键，NBT 工具 / 战利品表也能读；</li>
 *   <li>{@code BLOCK_ENTITY_DATA}（{@link BlockItem#setBlockEntityData}）：原版 BlockItem 放置时
 *       直接 {@code loadWithComponents}，是放置的主路径。</li>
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
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel)) {
            return;
        }
        HolderLookup.Provider registries = event.getLevel().registryAccess();
        CompoundTag content = vessel.saveContent(registries);
        for (ItemEntity drop : event.getDrops()) {
            patchDrop(drop.getItem(), vessel, content, registries);
        }
    }

    private static void patchDrop(ItemStack stack, FluidVesselBlockEntity vessel, CompoundTag content,
                                  HolderLookup.Provider registries) {
        if (!(stack.getItem() instanceof FluidVesselItem)) {
            return;     // 万一战利品表掉的是别的东西，不动它
        }

        // ① 数据组件（物品形态权威流体）
        if (!vessel.tank().isEmpty()) {
            FluidVesselItem.setFluid(stack, vessel.tank().getFluid());
        }

        // ② CUSTOM_DATA（煤油灯/集气瓶同款键，NBT 工具可读）
        if (!content.isEmpty()) {
            CompoundTag custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            custom.merge(content.copy());
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));

            // ③ BLOCK_ENTITY_DATA（原版放置主路径）
            BlockItem.setBlockEntityData(stack, vessel.getType(), content.copy());
        }
        // 让 tooltip / 渲染立刻读到新数据（物品栈在掉落物实体里，无需额外同步）
    }
}
