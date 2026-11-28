package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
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
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import org.jetbrains.annotations.Nullable;

/**
 * 烧杯 / 圆底烧瓶<b>物品形态</b>右键流体方块（Create 储罐、其它模组储罐、本模组容器方块……）时的
 * 取液 / 倒液（#26）。
 *
 * <h2>为什么不用 {@link FluidVesselItem#useOn}</h2>
 * <p>1.1.7 实机复现「储罐流体减少了，但手持容器没增加」的根因在 <b>创造模式</b>：</p>
 * <ul>
 *   <li>方块交互先于物品交互（1.21.1 {@code ServerPlayerGameMode#useItemOn} 先调
 *       {@code BlockState#useItemOn}，返回 PASS 才轮到 {@code ItemStack#useOn}）；</li>
 *   <li>Create 的 {@code FluidTankBlock#useItemOn} 在<b>创造模式玩家 / 创造储罐</b>时自己接管：
 *       {@code FluidHelper.tryFillItemFromBE} → {@code GenericItemFilling.fillItem} 在创造模式下
 *       只填「手持物品的副本」，随后 {@code capability.drain(EXECUTE)} 已经把储罐抽掉，
 *       但 {@code if (!player.isCreative()) placeItemBackInInventory(out)} 会把灌好的副本丢掉
 *       （原版桶在创造模式「不变」的语义）；</li>
 *   <li>于是储罐 -N mB、手持容器纹丝不动，正是 #26 的现象。</li>
 * </ul>
 * <p>本模组自己的 {@link FluidVesselBlock} 走 NeoForge {@code FluidUtil.interactWithFluidHandler}，
 * 而 {@code tryFillContainerAndStow} 在创造模式下同样返回「未修改的原始容器」，所以创造模式下
 * 点击任何用这套语义的方块都会丢液。</p>
 *
 * <h2>做法</h2>
 * <p>照抄注射器的方案（{@link com.zhushi.synthesis.content.syringe.SyringeTankFilling}）：
 * 抢在方块逻辑之前用 {@link PlayerInteractEvent.RightClickBlock} 接管，只在
 * 「确实能抽 / 确实能倒」时才取消事件；容量、异种流体、空储罐等不满足的情况原样放行，
 * 让方块自己的逻辑继续。写回一律用 {@code player.setItemInHand(...)}，创造模式也照常写
 * ——容器里的内容是数据组件，不该套用原版「创造模式桶不变」的取舍。</p>
 *
 * <p>双端：客户端只做 <b>模拟</b> 判断（能搬就取消 + SUCCESS，避免本地再跑一遍方块逻辑），
 * 真正的搬运与写回只在服务端执行。</p>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID)
public final class VesselTankTapping {

    private VesselTankTapping() {
    }

    /** 先按点击面取，取不到再按无面取（Create 储罐、本模组储罐两种都暴露）。 */
    @Nullable
    static IFluidHandler findFluidHandler(Level level, BlockPos pos, @Nullable Direction face) {
        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, face);
        if (handler == null) {
            handler = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
        }
        return handler;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        if (!(held.getItem() instanceof FluidVesselItem)) {
            return;
        }
        // 潜行 = 放置容器方块 / 塞固体，让位给原有逻辑
        if (player.isShiftKeyDown()) {
            return;
        }
        Level level = event.getLevel();
        // 本模组自己的容器方块由方块逻辑自己处理（普通右键 = 往格子里塞一只，
        // 潜行右键才是换流体），这里让位，否则永远叠不上去
        if (level.getBlockState(event.getPos()).getBlock() instanceof FluidVesselBlock) {
            return;
        }
        IFluidHandler tank = findFluidHandler(level, event.getPos(), event.getFace());
        if (tank == null) {
            return;
        }

        InteractionHand hand = event.getHand();
        // 在副本上模拟（VesselFluidItemHandler 直接改传入的 ItemStack）
        ItemStack working = held.copy();
        IFluidHandlerItem itemHandler = new VesselFluidItemHandler(working);

        // 先试「储罐 → 容器」，不行再试「容器 → 储罐」；模拟为空说明这次右键没有可搬运的东西，放行
        boolean pull = !FluidUtil.tryFluidTransfer(itemHandler, tank, Integer.MAX_VALUE, false).isEmpty();
        boolean pour = !pull && !FluidUtil.tryFluidTransfer(tank, itemHandler, Integer.MAX_VALUE, false).isEmpty();
        if (!pull && !pour) {
            return;
        }

        if (level.isClientSide) {
            // 客户端只负责「这次右键被消费了」的预测，不改任何数据
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }

        FluidStack moved = pull
                ? FluidUtil.tryFluidTransfer(itemHandler, tank, Integer.MAX_VALUE, true)
                : FluidUtil.tryFluidTransfer(tank, itemHandler, Integer.MAX_VALUE, true);
        if (moved.isEmpty()) {
            // 执行阶段失败（模拟成功但真执行没搬动，几乎不会发生）：不取消，交还方块逻辑
            return;
        }

        // 成品容器（内容在数据组件里，getContainer() 就是被改过的副本）
        player.setItemInHand(hand, itemHandler.getContainer());
        playTransferSound(level, player, moved, pull);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** 吸取 = 装瓶音（BUCKET_FILL），倒出 = 倒空音（BUCKET_EMPTY），与物品形态的 useOn 一致。 */
    private static void playTransferSound(Level level, Player player, FluidStack fluid, boolean pulling) {
        var sound = fluid.getFluidType().getSound(fluid,
                pulling ? SoundActions.BUCKET_FILL : SoundActions.BUCKET_EMPTY);
        level.playSound(null, player.blockPosition(),
                sound != null ? sound : (pulling ? SoundEvents.BUCKET_FILL : SoundEvents.BUCKET_EMPTY),
                SoundSource.PLAYERS, 0.8F, 1.0F);
    }
}
