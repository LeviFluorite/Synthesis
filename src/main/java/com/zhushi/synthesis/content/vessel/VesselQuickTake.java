package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * 容器方块的「<b>潜行 + 空手右键 = 整只取进背包（内容随物品走）</b>」快捷操作。
 *
 * <h2>为什么要抢在方块交互之前</h2>
 * <p>原版 {@code ServerPlayerGameMode#useItemOn} 里有一段：</p>
 * <pre>
 * boolean flag  = !主手.isEmpty() || !副手.isEmpty();
 * boolean flag1 = player.isSecondaryUseActive() && flag && !(两侧都 doesSneakBypassUse);
 * if (event.getUseBlock().isTrue() || (event.getUseBlock().isDefault() && !flag1)) {
 *     ... blockstate.useItemOn(...) / useWithoutItem(...)
 * }
 * </pre>
 * <p>也就是说：<b>只要副手拿着东西</b>（火把、盾牌、另一只容器……），潜行右键时原版会
 * 整段跳过方块交互，{@link FluidVesselBlock#useWithoutItem} 根本不会被调用 —— 表现就是
 * 「对着烧杯潜行+右键没反应」。这个事件在方块交互之前触发，正好补上：</p>
 * <ul>
 *   <li>条件严格限定「<b>潜行 + 主手空 + 目标是容器方块</b>」，其它情况一律放行；</li>
 *   <li>客户端只取消事件做预测，真正的取出在服务端（{@link FluidVesselBlock#takeVessel}）；</li>
 *   <li>取出成功后取消事件，避免再走一遍方块/物品逻辑造成二次操作。</li>
 * </ul>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID)
public final class VesselQuickTake {

    private VesselQuickTake() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        // 只接管「空手」：手上有容器 / 固体时保留原有语义（叠放、换液、塞固体）
        if (!player.getMainHandItem().isEmpty()) {
            return;
        }
        Level level = event.getLevel();
        if (!(level.getBlockState(event.getPos()).getBlock() instanceof FluidVesselBlock)) {
            return;
        }
        if (level.isClientSide) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (FluidVesselBlock.takeVessel(level, event.getPos(), event.getHitVec(), player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }
}
