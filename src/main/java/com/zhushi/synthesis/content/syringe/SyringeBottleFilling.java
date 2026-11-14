package com.zhushi.synthesis.content.syringe;

import com.simibubi.create.content.fluids.potion.PotionFluid;
import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 药水瓶 → 注射器：右键时把药水抽进另一只手的注射器（{@code docs/syringe.md} §7）。
 *
 * <p>为什么必须用事件抢：药水瓶在<b>主手</b>时，右键会走到 {@code PotionItem#use} 把药喝掉，
 * 只能靠 {@link PlayerInteractEvent.RightClickItem} 在 {@code Item#use} 之前拦截。</p>
 *
 * <p>双端都取消（{@code setCancellationResult(SUCCESS) + setCanceled(true)}）：
 * 客户端 {@code MultiPlayerGameMode.useItem} 与服务端 {@code ServerPlayerGameMode.useItem}
 * 都先过这个事件，双端一致取消才不会出现"客户端喝了、服务端没喝"。逻辑本身只在服务端跑。</p>
 */
// 不写 bus = ...：注解默认就是 Bus.GAME（21.1 里 Bus 已标记 @Deprecated，能省一个警告）
@EventBusSubscriber(modid = SynthesisMod.MOD_ID)
public final class SyringeBottleFilling {

    private SyringeBottleFilling() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack used = event.getItemStack();
        if (!isPotionBottle(used)) {
            return;                                     // 手里点的不是药水瓶
        }

        Player player = event.getEntity();
        InteractionHand otherHand = event.getHand() == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack syringe = player.getItemInHand(otherHand);
        if (!(syringe.getItem() instanceof SyringeItem)) {
            return;                                     // 另一只手不是注射器
        }

        PotionContents contents = used.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!contents.hasEffects()) {
            return;                                     // 水瓶：不拦，让原版照常喝
        }

        int current = SyringeItem.getAmount(syringe);
        if (current >= SyringeItem.CAPACITY) {
            return;                                     // 针已满：不拦，交给原版（喝掉）
        }
        // 一瓶药水 = 250 mB 的 create:potion（带 POTION_CONTENTS 组件补丁，颜色/效果都靠它）
        FluidStack incoming = PotionFluid.of(SyringeItem.CAPACITY, contents, PotionFluid.BottleType.REGULAR);
        if (current > 0 && !FluidStack.isSameFluidSameComponents(SyringeItem.getFluid(syringe), incoming)) {
            return;                                     // 针里是别的流体/别的药水：不覆盖，交给原版
        }

        // 双端取消：客户端不许先喝一口，服务端负责真正装填
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (event.getLevel().isClientSide) {
            return;
        }

        SyringeItem.migrateLegacy(syringe);              // 旧存档先落盘成新组件（§10）
        SyringeItem.setFluid(syringe, incoming);         // 一瓶 = 250 mB = 满针
        consumeBottle(player, used, event.getHand());
        player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
    }

    /** 包级可见：{@link SyringeItem#use} 里也用，避免复制。 */
    static boolean isPotionBottle(ItemStack stack) {
        return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION);
    }

    /** 消耗药水瓶并把玻璃瓶还给玩家（创造模式同样消耗 —— 规则统一，§7.4 / §8.3）。 */
    static void consumeBottle(Player player, ItemStack bottle, InteractionHand hand) {
        bottle.shrink(1);
        ItemStack empty = new ItemStack(Items.GLASS_BOTTLE);
        if (bottle.isEmpty()) {
            player.setItemInHand(hand, empty);
        } else if (!player.getInventory().add(empty)) {
            player.drop(empty, false);
        }
    }
}
