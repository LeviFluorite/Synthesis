package com.zhushi.synthesis.content.conveyor;

import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * 粘性传送带上的一份在途物品（连续位置模型，概念对应 Create 的 TransportedItemStack）。
 *
 * <p>{@code position} 为本格内的连续位置：0 = 入口端，1 = 出口端（沿通道运输方向）。
 * 跨格转移时携带溢出余量，实现平滑跨格。
 */
public class TransportedStack implements Comparable<TransportedStack> {

    public ItemStack stack;
    /** 本格内位置：0=入口端，1=出口端 */
    public float position;
    /** 上一 tick 位置（渲染插值） */
    public float prevPosition;
    /** 插入来源方向（物流元件/掉落物吸附） */
    public Direction insertedFrom;

    public TransportedStack(ItemStack stack, float position, Direction insertedFrom) {
        this.stack = stack;
        this.position = position;
        this.prevPosition = position;
        this.insertedFrom = insertedFrom;
    }

    /** 复制并换算到下一格的位置（跨格携带余量） */
    public TransportedStack carryOver() {
        return new TransportedStack(stack.copy(), position - 1f, insertedFrom);
    }

    @Override
    public int compareTo(@NotNull TransportedStack other) {
        return Float.compare(position, other.position);
    }

    public CompoundTag write(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("Item", stack.save(registries));
        tag.putFloat("Pos", position);
        tag.putFloat("PrevPos", prevPosition);
        if (insertedFrom != null) {
            tag.putString("From", insertedFrom.getName());
        }
        return tag;
    }

    public static TransportedStack read(CompoundTag tag, HolderLookup.Provider registries) {
        ItemStack stack = ItemStack.parseOptional(registries, tag.getCompound("Item"));
        TransportedStack ts = new TransportedStack(stack, tag.getFloat("Pos"), null);
        ts.prevPosition = tag.getFloat("PrevPos");
        String from = tag.getString("From");
        if (!from.isEmpty()) {
            ts.insertedFrom = Direction.byName(from);
        }
        return ts;
    }
}
