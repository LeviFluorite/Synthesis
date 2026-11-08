package com.zhushi.synthesis.content.syringe;

import com.google.common.collect.ImmutableList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 注射器 —— 手持式药水注射工具（{@code synthesis:syringe}）。
 *
 * <p>数据模型（见 {@code docs/syringe.md} §3）：</p>
 * <ul>
 *   <li>{@link DataComponents#POTION_CONTENTS}：针内是什么药水（原版 {@link PotionContents}，自带 Codec）；</li>
 *   <li>{@link DataComponents#CUSTOM_DATA} 的 {@code PotionAmount}（int，0..{@link #CAPACITY}）：还剩多少 mB。</li>
 * </ul>
 *
 * <p>交互：已装药时右键对自己注射（时长 ×1.5、等级 +1），随后清空回到空针；
 * 空针时若另一只手拿着药水瓶，则把整瓶药水（250 mB）抽进针里。</p>
 */
public class SyringeItem extends Item {

    /** 容量：250 mB，恰好等于 Create 的一瓶药水（1 瓶 = 1 满针）。 */
    public static final int CAPACITY = 250;
    /** CUSTOM_DATA 里的灌注量键（清空时只删这个键，不整个删组件）。 */
    public static final String AMOUNT_KEY = "PotionAmount";

    public SyringeItem(Properties properties) {
        super(properties);
    }

    // ========== 组件读写（§3.3）==========

    /** 读药水内容；没有就返回 {@link PotionContents#EMPTY}（不要返回 null）。 */
    public static PotionContents getContents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    /** 读灌注量（mB）；没组件返回 0。 */
    public static int getAmount(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getInt(AMOUNT_KEY);
    }

    /** 是否可注射：有量 + 有实际效果。 */
    public static boolean isCharged(ItemStack stack) {
        return getAmount(stack) > 0 && getContents(stack).hasEffects();
    }

    /**
     * 写入药水。amount &lt;= 0 或 contents 无效果时等价于 {@link #clear(ItemStack)}；
     * amount 会被 clamp 到 0..{@link #CAPACITY}。
     */
    public static void setPotion(ItemStack stack, PotionContents contents, int amount) {
        int clamped = Mth.clamp(amount, 0, CAPACITY);
        if (clamped <= 0 || contents == null || !contents.hasEffects()) {
            clear(stack);
            return;
        }
        stack.set(DataComponents.POTION_CONTENTS, contents);
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putInt(AMOUNT_KEY, clamped);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /**
     * 变回空针（§3.4）：删药水组件 + <b>只</b>删 {@code PotionAmount} 这个键；
     * CUSTOM_DATA 被删空时整个移除，避免留下空的 {@code {}} 污染 NBT。
     */
    public static void clear(ItemStack stack) {
        stack.remove(DataComponents.POTION_CONTENTS);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag = data.copyTag();
            if (tag.contains(AMOUNT_KEY)) {
                tag.remove(AMOUNT_KEY);
                if (tag.isEmpty()) {
                    stack.remove(DataComponents.CUSTOM_DATA);
                } else {
                    stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                }
            }
        }
    }

    /**
     * 两种药水是否"同一种"：效果列表相同 + 颜色相同即可。
     * {@code getAllEffects()} 是 Iterable（不是 Collection），用 Guava 的 ImmutableList 拷贝后比较。
     */
    public static boolean samePotion(PotionContents a, PotionContents b) {
        return ImmutableList.copyOf(a.getAllEffects()).equals(ImmutableList.copyOf(b.getAllEffects()))
                && a.customColor().equals(b.customColor());
    }

    // ========== 交互（§7.3 / §8）==========

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // 已装药 → 注射（只对自己施加，注射后一律清空）
        if (isCharged(stack)) {
            if (level.isClientSide) {
                return InteractionResultHolder.success(stack);   // 客户端只负责动作，真正注射在服务端
            }
            doInject(level, player, stack);
            return InteractionResultHolder.success(stack);
        }

        // 空针 + 另一只手的药水瓶 → 抽药（药水瓶在主手的那条路径由 SyringeBottleFilling 抢先拦截）
        InteractionHand otherHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack other = player.getItemInHand(otherHand);
        if (SyringeBottleFilling.isPotionBottle(other)) {
            PotionContents contents = other.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            if (contents.hasEffects()) {
                if (!level.isClientSide) {
                    setPotion(stack, contents, CAPACITY);           // 一瓶 = 250 mB = 满针
                    SyringeBottleFilling.consumeBottle(player, other, otherHand);
                    player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
                }
                return InteractionResultHolder.success(stack);
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    /**
     * 服务端注射（§8.4）：逐条施加 {@code duration = max(1, ceil(d × 1.5))} / {@code amplifier = a + 1}，
     * 随后清空药水回到空针，并给 20 tick 冷却。
     */
    private static void doInject(Level level, Player player, ItemStack syringe) {
        PotionContents contents = getContents(syringe);
        if (!contents.hasEffects()) {
            clear(syringe);
            return;
        }

        for (MobEffectInstance base : contents.getAllEffects()) {
            int duration = Math.max(1, (int) Math.ceil(base.getDuration() * 1.5D));
            int amplifier = base.getAmplifier() + 1;
            player.addEffect(new MobEffectInstance(base.getEffect(), duration, amplifier,
                    base.isAmbient(), base.isVisible(), base.showIcon()));
        }

        clear(syringe);                        // 变回空针（§3.4），创造模式也一样清空
        level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_EMPTY,
                SoundSource.PLAYERS, 0.7F, 1.3F);
        player.getCooldowns().addCooldown(syringe.getItem(), 20);
    }

    // ========== Tooltip（§8.5）==========

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int amount = getAmount(stack);
        PotionContents contents = getContents(stack);
        if (amount <= 0 || !contents.hasEffects()) {
            tooltip.add(Component.translatable("item.synthesis.syringe.empty", 0, CAPACITY)
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.synthesis.syringe.amount", amount, CAPACITY)
                    .withStyle(ChatFormatting.GRAY));
            contents.addPotionTooltip(tooltip::add, 1.0F, 20.0F);
        }
        // 固定提示行，永远显示在最后（§8.5 正文；文案在 lang 文件里，由资源节点补）
        tooltip.add(Component.translatable("item.synthesis.syringe.boost")
                .withStyle(ChatFormatting.DARK_PURPLE));
    }
}
