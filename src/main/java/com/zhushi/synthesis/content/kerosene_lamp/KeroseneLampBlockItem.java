package com.zhushi.synthesis.content.kerosene_lamp;

import com.zhushi.synthesis.util.ChemUnits;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 煤油灯的自定义 BlockItem —— 放置时恢复内部煤油与点亮状态，物品 tooltip 显示灯内液体。
 *
 * <p><b>数据载体</b>：{@code CUSTOM_DATA} 里的两个键（与战利品表
 * {@code copy_custom_data}、潜行扳手拆除共用同一套格式）：</p>
 * <ul>
 *   <li>{@link #TAG_TANK_CONTENT}：Create 流体槽的完整 NBT（子键 {@code Fluid} 是
 *       {@link FluidStack#save(HolderLookup.Provider)} 的完整 FluidStack NBT，含数据组件）；</li>
 *   <li>{@link #TAG_FLUID_STACK}：完整 FluidStack NBT 的镜像键（与 {@code GasCollectorItem}
 *       的 {@code "FluidStack"} 写法一致，旧物品/外部工具只写它时也能恢复）；</li>
 *   <li>{@link #TAG_IS_LIT}：是否点亮。</li>
 * </ul>
 *
 * <p>旧版本（≤0.1.49）把同一份 NBT 放在 {@code BLOCK_ENTITY_DATA} 组件里，读取时兼容。</p>
 */
public class KeroseneLampBlockItem extends BlockItem {

    /** 流体槽完整 NBT（子键 Fluid = 完整 FluidStack NBT） */
    public static final String TAG_TANK_CONTENT = "TankContent";
    /** 完整 FluidStack NBT 镜像键（GasCollectorItem 同款） */
    public static final String TAG_FLUID_STACK = "FluidStack";
    /** 点亮状态 */
    public static final String TAG_IS_LIT = "IsLit";

    private static final String SPACING = "    ";

    public KeroseneLampBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    // ========== 保存 / 读取 ==========

    /**
     * 把 BE 里的液体与点亮状态写进方块物品的 CUSTOM_DATA。
     *
     * <p>战利品表（正常挖掘/爆炸掉落）与潜行扳手拆除都用这一套键，
     * 保证「怎么掉的都能活过来」。</p>
     */
    public static ItemStack saveLampData(ItemStack stack, KeroseneLampBlockEntity be, boolean lit,
                                         HolderLookup.Provider registries) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();

        if (!be.tankInventory.isEmpty()) {
            CompoundTag tankTag = be.tankInventory.writeToNBT(registries, new CompoundTag());
            tag.put(TAG_TANK_CONTENT, tankTag);
            if (tankTag.contains("Fluid")) {
                tag.put(TAG_FLUID_STACK, tankTag.getCompound("Fluid").copy());
            }
        } else {
            tag.remove(TAG_TANK_CONTENT);
            tag.remove(TAG_FLUID_STACK);
        }

        if (lit) {
            tag.putBoolean(TAG_IS_LIT, true);
        } else {
            tag.remove(TAG_IS_LIT);
        }

        if (tag.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        return stack;
    }

    /** 读取灯物品的 NBT：优先 CUSTOM_DATA，旧物品回退 BLOCK_ENTITY_DATA。 */
    public static CompoundTag getLampData(ItemStack stack) {
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData != null) {
            CompoundTag tag = customData.copyTag();
            if (tag.contains(TAG_TANK_CONTENT) || tag.contains(TAG_FLUID_STACK) || tag.contains(TAG_IS_LIT)) {
                return tag;
            }
        }
        CustomData blockEntityData = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return blockEntityData != null ? blockEntityData.copyTag() : new CompoundTag();
    }

    /** 读取灯物品内保存的液体（完整 FluidStack，含数据组件）。 */
    public static FluidStack getLampFluid(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        if (registries == null) return FluidStack.EMPTY;
        CompoundTag tag = getLampData(stack);

        if (tag.contains(TAG_TANK_CONTENT)) {
            // TankContent.Fluid 就是 fluid.save(provider) 的完整 NBT
            FluidStack parsed = FluidStack.parseOptional(registries,
                    tag.getCompound(TAG_TANK_CONTENT).getCompound("Fluid"));
            if (!parsed.isEmpty()) return parsed;
        }
        if (tag.contains(TAG_FLUID_STACK)) {
            FluidStack parsed = FluidStack.parseOptional(registries, tag.getCompound(TAG_FLUID_STACK));
            if (!parsed.isEmpty()) return parsed;
        }
        return FluidStack.EMPTY;
    }

    /** 灯物品是否处于「点亮」状态（拆下来/挖掉时由 {@link #TAG_IS_LIT} 带出来）。 */
    public static boolean isLit(ItemStack stack) {
        return getLampData(stack).getBoolean(TAG_IS_LIT);
    }

    /**
     * 灯物品当前能提供的光照等级：熄灭或空灯 → 0；否则按 {@link KeroseneLampLight} 的液量分档。
     * 方块版（BE 的 minecraft:light）与手持动态光源都走这套口径。
     */
    public static int getLightLevel(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        if (!isLit(stack)) return KeroseneLampLight.LEVEL_NONE;
        return KeroseneLampLight.levelFor(getLampFluid(stack, registries), true);
    }

    // ========== 放置时恢复 ==========

    /**
     * 放置方块时，从物品 Data Component 恢复流体和点亮状态。
     * 父类只认 BLOCK_ENTITY_DATA；CUSTOM_DATA（我们与战利品表的载体）由本方法手动还原。
     */
    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack,
                                                 BlockState state) {
        // 父类处理 BLOCK_ENTITY_DATA → 自动还原到 BlockEntity
        super.updateCustomBlockEntityTag(pos, level, player, stack, state);

        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof KeroseneLampBlockEntity lampBE) {
                CompoundTag tag = getLampData(stack);

                // —— 恢复流体（完整 FluidStack NBT）——
                if (tag.contains(TAG_TANK_CONTENT)) {
                    lampBE.tankInventory.readFromNBT(level.registryAccess(), tag.getCompound(TAG_TANK_CONTENT));
                    lampBE.setChanged();
                } else if (tag.contains(TAG_FLUID_STACK)) {
                    CompoundTag tankTag = new CompoundTag();
                    tankTag.put("Fluid", tag.getCompound(TAG_FLUID_STACK).copy());
                    lampBE.tankInventory.readFromNBT(level.registryAccess(), tankTag);
                    lampBE.setChanged();
                }

                // —— 恢复点亮状态 ——
                if (tag.getBoolean(TAG_IS_LIT)) {
                    level.setBlock(pos, state.setValue(KeroseneLampBlock.LIT, true), 3);
                }

                // 立即重建动态光源（否则要等下一个 20 tick 的节流刷新）
                lampBE.updateLight();
            }
        }
        return false;
    }

    // ========== Tooltip ==========

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag tag = getLampData(stack);
        FluidStack fluid = getLampFluid(stack, context.registries());

        if (fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("tooltip.synthesis.kerosene_lamp.empty",
                            KeroseneLampBlockEntity.CAPACITY))
                    .withStyle(ChatFormatting.GRAY));
        } else {
            // 体积 / 流体名 / 物质的量格式统一走 ChemUnits（与集气瓶、JEI 槽位同一口径）；
            // 表外流体（药水等）没有化学计量意义，不显示 mol 行。
            String amountMb = ChemUnits.formatMb(fluid.getAmount());
            if (ChemUnits.hasMolTableEntry(fluid.getFluid())) {
                tooltip.add(Component.literal(SPACING)
                        .append(Component.translatable("tooltip.synthesis.kerosene_lamp.content",
                                amountMb, fluid.getHoverName(),
                                ChemUnits.formatMolTooltip(ChemUnits.molOf(fluid))))
                        .withStyle(ChatFormatting.GOLD));
            } else {
                tooltip.add(Component.literal(SPACING)
                        .append(Component.translatable("tooltip.synthesis.kerosene_lamp.content_no_mol",
                                amountMb, fluid.getHoverName()))
                        .withStyle(ChatFormatting.GOLD));
            }
        }

        if (tag.getBoolean(TAG_IS_LIT)) {
            // 点亮状态 + 当前光照等级（液量跨档时等级会变；手持时由客户端动态光源按这个等级照亮）
            int lightLevel = getLightLevel(stack, context.registries());
            if (lightLevel > 0) {
                tooltip.add(Component.literal(SPACING)
                        .append(Component.translatable("tooltip.synthesis.kerosene_lamp.lit_level", lightLevel))
                        .withStyle(ChatFormatting.YELLOW));
            } else {
                tooltip.add(Component.literal(SPACING)
                        .append(Component.translatable("tooltip.synthesis.kerosene_lamp.lit"))
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
    }
}
