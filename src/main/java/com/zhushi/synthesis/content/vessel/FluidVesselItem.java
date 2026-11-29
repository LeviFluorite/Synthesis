package com.zhushi.synthesis.content.vessel;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import com.zhushi.synthesis.client.TooltipExpansion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 圆底烧瓶 / 烧杯的<b>物品形态</b>（#13）—— 双形态容器的携带端。
 *
 * <p>它是 {@link BlockItem} 的子类，所以：</p>
 * <ul>
 *   <li><b>潜行 + 右键</b> → 走父类放置逻辑，变成方块（放进世界的 BE 里）；</li>
 *   <li><b>普通右键流体容器方块</b> → 空容器从目标抽液（最多自身容量），有液则倒入目标；</li>
 *   <li>手持时也是一个标准物品流体容器（{@code Capabilities.FluidHandler.ITEM}），
 *       可以被 Create 注液机 / 物品排水口 / 管道直接灌满或抽干。</li>
 * </ul>
 *
 * <p>物品里的流体存两份：权威数据是数据组件 {@code synthesis:vessel_fluid}
 * （{@link VesselFluidComponents}，物品能力读写不需要注册表）；另外在破坏方块时把
 * {@code TankContent / FluidStack / Inventory} 同时写进 {@code CUSTOM_DATA} 与
 * {@code BLOCK_ENTITY_DATA}（见 {@link VesselDropEvents}），放置时优先走原版
 * {@code BLOCK_ENTITY_DATA}，再回退到 {@code CUSTOM_DATA}。</p>
 */
public class FluidVesselItem extends BlockItem {

    public static final String TAG_TANK_CONTENT = FluidVesselBlockEntity.TAG_TANK_CONTENT;
    public static final String TAG_FLUID_STACK = FluidVesselBlockEntity.TAG_FLUID_STACK;
    public static final String TAG_INVENTORY = FluidVesselBlockEntity.TAG_INVENTORY;

    private final VesselKind kind;

    public FluidVesselItem(Block block, Properties properties, VesselKind kind) {
        super(block, properties);
        this.kind = kind;
    }

    /** 本物品对应的容器种类（容量 / 固体槽位）。 */
    public VesselKind kind() {
        return this.kind != null
                ? this.kind
                : (this.getBlock() instanceof FluidVesselBlock vessel ? vessel.kind() : VesselKind.ROUND_BOTTOM_FLASK);
    }

    /** 造一只该种类的空容器物品（掉落物 / 从方块里取出 / 渲染用）。 */
    public static ItemStack create(VesselKind kind) {
        return new ItemStack(kind == VesselKind.BEAKER
                ? com.zhushi.synthesis.SynthesisItems.BEAKER.get()
                : com.zhushi.synthesis.SynthesisItems.ROUND_BOTTOM_FLASK.get());
    }

    public int capacity() {
        return kind().capacity();
    }

    // ==================== 流体：数据组件（权威） ====================

    /** 读物品流体（不需要注册表）：只读数据组件。 */
    public static FluidStack getFluid(ItemStack stack) {
        SimpleFluidContent content = stack.get(VesselFluidComponents.VESSEL_FLUID.get());
        return content == null ? FluidStack.EMPTY : content.copy();
    }

    /** 读物品流体：数据组件优先，其次回退 CUSTOM_DATA / BLOCK_ENTITY_DATA 里的 NBT（掉落物 / 旧物品）。 */
    public static FluidStack getFluid(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        FluidStack fromComponent = getFluid(stack);
        if (!fromComponent.isEmpty() || registries == null) {
            return fromComponent;
        }
        return parseFluidFromTag(getContentTag(stack), registries);
    }

    /**
     * 写物品流体：量 clamp 到 [0, 容量]；空流体会把数据组件整个删掉。
     *
     * <p><b>同时清掉 NBT 兜底里的旧流体键</b>（{@code CUSTOM_DATA} / {@code BLOCK_ENTITY_DATA} 的
     * {@code TankContent} / {@code FluidStack}）。数据组件才是物品形态的权威内容：如果不同步清理，
     * 「破坏方块拿到的容器 → 用管道/右键把流体搬空 → 再放置」时，原版 {@code BlockItem} 会先用
     * 旧的 {@code BLOCK_ENTITY_DATA} 把流体还原回方块，出现「物品是空的、放下却又有液」。
     * 固体槽位（{@code Inventory}）与 BE 的 {@code id} 保留不动。</p>
     */
    public static void setFluid(ItemStack stack, FluidStack fluid) {
        stripStaleFluidTags(stack);
        if (fluid == null || fluid.isEmpty() || fluid.getAmount() <= 0) {
            stack.remove(VesselFluidComponents.VESSEL_FLUID.get());
            return;
        }
        int capacity = stack.getItem() instanceof FluidVesselItem item
                ? item.capacity() : VesselKind.ROUND_BOTTOM_FLASK.capacity();
        FluidStack clamped = fluid.copyWithAmount(Mth.clamp(fluid.getAmount(), 1, capacity));
        stack.set(VesselFluidComponents.VESSEL_FLUID.get(), SimpleFluidContent.copyOf(clamped));
    }

    /** 清掉 CUSTOM_DATA / BLOCK_ENTITY_DATA 里的流体键（只清流体，保留固体槽位与 BE id）。 */
    private static void stripStaleFluidTags(ItemStack stack) {
        stripFluidKeys(stack, DataComponents.CUSTOM_DATA);
        stripFluidKeys(stack, DataComponents.BLOCK_ENTITY_DATA);
    }

    private static void stripFluidKeys(ItemStack stack, DataComponentType<CustomData> type) {
        CustomData data = stack.get(type);
        if (data == null) {
            return;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_TANK_CONTENT, Tag.TAG_COMPOUND) && !tag.contains(TAG_FLUID_STACK, Tag.TAG_COMPOUND)) {
            return;     // 没有流体键，别碰它（避免把 Inventory / id 弄丢）
        }
        tag.remove(TAG_TANK_CONTENT);
        tag.remove(TAG_FLUID_STACK);
        if (tag.isEmpty()) {
            stack.remove(type);
        } else {
            stack.set(type, CustomData.of(tag));
        }
    }

    // ==================== 内容 NBT 兜底读写 ====================

    /** 物品上保存的内容 NBT：优先 CUSTOM_DATA（战利品表 / 掉落事件写的），否则回退 BLOCK_ENTITY_DATA。 */
    public static CompoundTag getContentTag(ItemStack stack) {
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null) {
            CompoundTag tag = custom.copyTag();
            if (tag.contains(TAG_TANK_CONTENT) || tag.contains(TAG_FLUID_STACK) || tag.contains(TAG_INVENTORY)) {
                return tag;
            }
        }
        CustomData blockEntityData = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return blockEntityData != null ? blockEntityData.copyTag() : new CompoundTag();
    }

    /** 从一份内容 NBT 解析流体（TankContent.Fluid 是完整 FluidStack NBT，FluidStack 是镜像）。 */
    public static FluidStack parseFluidFromTag(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains(TAG_TANK_CONTENT, Tag.TAG_COMPOUND)) {
            FluidStack parsed = FluidStack.parseOptional(registries,
                    tag.getCompound(TAG_TANK_CONTENT).getCompound("Fluid"));
            if (!parsed.isEmpty()) {
                return parsed;
            }
        }
        if (tag.contains(TAG_FLUID_STACK, Tag.TAG_COMPOUND)) {
            FluidStack parsed = FluidStack.parseOptional(registries, tag.getCompound(TAG_FLUID_STACK));
            if (!parsed.isEmpty()) {
                return parsed;
            }
        }
        return FluidStack.EMPTY;
    }

    /** 物品内部固体数量（Solid 物品总件数，用于 tooltip）。 */
    public static int countStoredItems(ItemStack stack) {
        CompoundTag content = getContentTag(stack);
        if (!content.contains(TAG_INVENTORY, Tag.TAG_COMPOUND)) {
            return 0;
        }
        ListTag items = content.getCompound(TAG_INVENTORY).getList("Items", Tag.TAG_COMPOUND);
        int count = 0;
        for (int i = 0; i < items.size(); i++) {
            // ItemStack NBT：1.20.5 起件数是 "count"（缺省 1），只数件数不需要反序列化组件
            count += Math.max(1, items.getCompound(i).getInt("count"));
        }
        return count;
    }

    // ==================== 交互 ====================

    /**
     * 潜行 → 放置成方块（父类 BlockItem）；否则 → 与点击到的流体容器方块交换流体。
     *
     * <p>注意客户端只回 {@link InteractionResult#SUCCESS} 做动作预测，实际搬运在服务端。</p>
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();

        if (player != null && player.isShiftKeyDown()) {
            return super.useOn(context);
        }

        BlockPos pos = context.getClickedPos();
        IFluidHandler target = VesselTankTapping.findFluidHandler(level, pos, context.getClickedFace());
        if (target == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        HolderLookup.Provider registries = level.registryAccess();
        FluidStack current = getFluid(stack, registries);

        if (current.isEmpty()) {
            // 空容器 → 从目标抽液，最多抽满自身容量
            FluidStack simulated = target.drain(capacity(), IFluidHandler.FluidAction.SIMULATE);
            if (simulated.isEmpty()) {
                return InteractionResult.PASS;
            }
            FluidStack drained = target.drain(simulated.getAmount(), IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) {
                return InteractionResult.PASS;
            }
            setFluid(stack, drained);
            level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1f, 1f);
            syncHeld(player, context.getHand(), stack);
            return InteractionResult.SUCCESS;
        }

        // 有液 → 倒入目标，倒不完的留在容器里
        int filled = target.fill(current, IFluidHandler.FluidAction.EXECUTE);
        if (filled <= 0) {
            return InteractionResult.PASS;
        }
        FluidStack remaining = current.copy();
        remaining.shrink(filled);
        setFluid(stack, remaining);
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
        syncHeld(player, context.getHand(), stack);
        return InteractionResult.SUCCESS;
    }

    /**
     * 放置成方块时的创造模式消耗（#37）。
     *
     * <p>原版 {@code ServerPlayerGameMode#useItemOn} 在创造模式下会先记下手持数量、调用
     * {@code useOn}、再把数量<b>恢复</b>回去，所以无论 {@code place()} 里怎么 {@code shrink}
     * 都会被抹掉。这里换个做法：<b>把整个手持槽换成新的栈</b>——原版恢复数量时改的是旧对象，
     * 已经不在玩家手上了，于是消耗生效。</p>
     */
    @Override
    public net.minecraft.world.InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext context) {
        net.minecraft.world.InteractionResult result = super.place(context);
        Player player = context.getPlayer();
        if (result.consumesAction() && player != null
                && !context.getLevel().isClientSide
                && player.getAbilities().instabuild) {
            InteractionHand hand = context.getHand();
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof FluidVesselItem && !held.isEmpty()) {
                ItemStack remaining = held.getCount() > 1
                        ? held.copyWithCount(held.getCount() - 1)
                        : ItemStack.EMPTY;
                player.setItemInHand(hand, remaining);
            }
        }
        return result;
    }

    /** 把改好的 ItemStack 写回手上（部分第三方代码会传副本，写回最保险）。 */
    private static void syncHeld(@Nullable Player player, InteractionHand hand, ItemStack stack) {
        if (player != null) {
            player.setItemInHand(hand, stack);
        }
    }

    /**
     * 放置时恢复内容：父类先按 {@code BLOCK_ENTITY_DATA} 还原 BE，这里再补两条兜底——
     * {@code CUSTOM_DATA}（战利品表路径 / 旧物品）与物品数据组件里的流体（被管道灌过、还没落进 NBT）。
     *
     * <p>数据组件的优先级<b>高于</b>两种 NBT 兜底：{@link #setFluid} 每次写组件都会清掉 NBT 里的旧流体键，
     * 所以「组件存在 = 物品当前真实内容」；组件不存在时才让 NBT 说了算（兼容 1.1.7 之前的老物品）。</p>
     */
    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player,
                                                 ItemStack stack, BlockState state) {
        boolean handled = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
        if (level.isClientSide) {
            return handled;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel)) {
            return handled;
        }
        HolderLookup.Provider registries = level.registryAccess();

        // ① CUSTOM_DATA 里的固体槽位（以及老物品的流体）——只覆盖 NBT 里确实存在的键
        CompoundTag custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!custom.isEmpty()) {
            vessel.loadContent(custom, registries);
            handled = true;
        }

        // ② 数据组件是权威内容：非空就覆盖 NBT 里可能残留的旧流体（见 setFluid 的清理逻辑）
        if (stack.has(VesselFluidComponents.VESSEL_FLUID.get()) && vessel.tank() != null) {
            vessel.tank().setFluid(getFluid(stack));
            vessel.setChanged();
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
            handled = true;
        }
        return handled;
    }

    // ==================== Tooltip ====================

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int capacity = capacity();
        FluidStack fluid = getFluid(stack, context.registries());
        if (fluid.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.empty", capacity)
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.fluid",
                            fluid.getHoverName(), fluid.getAmount(), capacity)
                    .withStyle(ChatFormatting.AQUA));
            // #39：物质量跟着「内容物」走（100 mB 气体 = 0.00446 mol 也显示得出来），
            // 不再让通用 tooltip 给容器本体标一个「9 mol」
            if (com.zhushi.synthesis.util.ChemUnits.hasMolTableEntry(fluid.getFluid())) {
                tooltip.add(Component.translatable("tooltip.synthesis.vessel.fluid.mol",
                                com.zhushi.synthesis.util.ChemUnits.formatMolTooltip(
                                        com.zhushi.synthesis.util.ChemUnits.molOf(fluid)))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        int stored = countStoredItems(stack);
        if (stored > 0) {
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.items", stored, kind().slots())
                    .withStyle(ChatFormatting.GRAY));
        }
        // #38：默认只给一句「按住展开」，详细用法按住 Shift / Ctrl 才逐条列出（Create 同款习惯）
        if (TooltipExpansion.expanded()) {
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.usage.place")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.usage.stack")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.usage.tap")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.usage.take")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.synthesis.vessel.usage.other")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.synthesis.usage.hold")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
