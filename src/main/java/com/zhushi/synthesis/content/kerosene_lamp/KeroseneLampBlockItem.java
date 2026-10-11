package com.zhushi.synthesis.content.kerosene_lamp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 煤油灯的自定义 BlockItem — 在放置时恢复流体和点亮状态。
 * 使用 Minecraft 1.21 Data Components API 存储自定义数据。
 * 手持点亮煤油灯时可作为光源，照亮周围区域。
 */
public class KeroseneLampBlockItem extends BlockItem {

    public KeroseneLampBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    /**
     * 放置方块时，从物品 Data Component 恢复流体和点亮状态。
     * 使用 BLOCK_ENTITY_DATA 组件的父类标准机制还原流体数据，
     * 再手动处理 IsLit 状态。
     */
    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state) {
        // 父类处理 BLOCK_ENTITY_DATA → 自动还原到 BlockEntity
        super.updateCustomBlockEntityTag(pos, level, player, stack, state);

        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof KeroseneLampBlockEntity lampBE) {
                // 优先读取 CUSTOM_DATA（v0.1.50+），向后兼容 BLOCK_ENTITY_DATA（<=0.1.49）
                CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
                if (customData == null) {
                    customData = stack.get(DataComponents.BLOCK_ENTITY_DATA);
                }
                if (customData != null) {
                    CompoundTag tag = customData.copyTag();
                    // —— 恢复流体 ——
                    if (tag.contains("TankContent")) {
                        lampBE.tankInventory.readFromNBT(level.registryAccess(), tag.getCompound("TankContent"));
                        lampBE.setChanged();
                    }
                    // —— 恢复点亮状态 ——
                    if (tag.getBoolean("IsLit")) {
                        level.setBlock(pos, state.setValue(KeroseneLampBlock.LIT, true), 3);
                    }
                }
            }
        }
        return false;
    }

    /**
     * ⚠ 手持光源说明：
     * 煤油灯掉落物已通过 BLOCK_ENTITY_DATA 保存 IsLit 状态。
     * 如果安装了 Oculus / Embeddium 动态光源等模组，
     * 它们会自动读取此数据并在手持时提供动态光照。
     * 在纯 NeoForge 环境下，手持物品不产生方块光照，
     * 但 Create 的机械手持有已点亮的灯时，仍会通过方块状态发光。
     */
}
