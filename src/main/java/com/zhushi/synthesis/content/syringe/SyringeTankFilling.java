package com.zhushi.synthesis.content.syringe;

import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * 储罐 → 注射器：手持注射器右键任何带流体能力的方块（Create 储罐、工作盆、管道、其它模组储罐……），
 * 从容器里抽最多 250 mB 灌进针里。
 *
 * <p>为什么用事件抢在方块逻辑之前：Create 的储罐在 {@code useItemOn} 里走
 * {@code FluidHelper.tryEmptyItemIntoBE/tryFillItemFromBE}，其"从储罐灌物品"依赖 Shift，
 * 且与注射器自身右键（对自己注射）语义冲突。这里用 {@link PlayerInteractEvent.RightClickBlock}
 * 在方块交互前接管：只有"针还有空间且流体兼容"时才取消事件，其余情况（已满、异种流体、容器为空）
 * 原样放行，让 Create 的原有交互继续生效。</p>
 *
 * <p>双端行为：客户端只取消交互并返回 SUCCESS（避免本地预测出一次空交互），
 * 真实抽取与写回只在服务端执行。</p>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID)
public final class SyringeTankFilling {

    private SyringeTankFilling() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!stack.is(SynthesisItems.SYRINGE.get())) {
            return;
        }
        Level level = event.getLevel();
        IFluidHandler tank = findFluidHandler(level, event.getPos(), event.getFace());
        if (tank == null) {
            return;
        }
        int space = SyringeItem.CAPACITY - SyringeItem.getAmount(stack);
        if (space <= 0) {
            return;                                     // 已满：放行，让 Create 的"倒进储罐"逻辑继续
        }
        FluidStack available = tank.drain(space, IFluidHandler.FluidAction.SIMULATE);
        if (available.isEmpty()) {
            return;                                     // 容器是空的
        }
        FluidStack stored = SyringeItem.getFluid(stack);
        if (!stored.isEmpty() && !FluidStack.isSameFluidSameComponents(stored, available)) {
            return;                                     // 异种流体：不混装，放行
        }

        if (level.isClientSide) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }

        ItemStack working = stack.copy();
        SyringeFluidHandler handler = new SyringeFluidHandler(working);
        int accepted = handler.fill(available, IFluidHandler.FluidAction.EXECUTE);
        if (accepted <= 0) {
            return;
        }
        FluidStack drained = tank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) {
            return;
        }
        event.getEntity().setItemInHand(event.getHand(), working);
        playFillSound(level, event.getEntity(), drained);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** 先按点击面取，取不到再按无面取（Create 储罐两种都暴露）。 */
    private static IFluidHandler findFluidHandler(Level level, BlockPos pos, Direction face) {
        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, face);
        if (handler == null) {
            handler = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
        }
        return handler;
    }

    private static void playFillSound(Level level, Player player, FluidStack fluid) {
        SoundEvent sound = fluid.getFluidType().getSound(fluid, SoundActions.BUCKET_FILL);
        level.playSound(null, player.blockPosition(),
                sound != null ? sound : SoundEvents.BUCKET_FILL,
                SoundSource.PLAYERS, 0.8F, 1.0F);
    }
}
