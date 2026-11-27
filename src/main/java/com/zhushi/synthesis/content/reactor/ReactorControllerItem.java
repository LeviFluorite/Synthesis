package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.AbstractTankControllerItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import org.jetbrains.annotations.NotNull;

/**
 * 反应器控制器物品 — 反应器 v3 的第一步（企划 §3 / 实施计划 A1）。
 *
 * <p>手持本物品右键一座 <b>Create 普通流体储罐</b>，整座储罐（宽 1..3 × 高 1..4）会被替换成
 * {@code synthesis:reactor} 多方块：每格消耗 1 个控制器（创造模式不消耗），与分馏塔 / 液化器
 * 控制器完全一致（公共逻辑见 {@link AbstractTankControllerItem}）。
 *
 * <p>与分馏塔控制器的两点差别，都是为了适配反应器自己的多方块方块实体：
 * <ol>
 *   <li><b>尺寸校验</b>：反应器是宽 1..3 × 高 1..4（{@link ReactorBlockEntity#MAX_WIDTH} /
 *       {@link ReactorBlockEntity#MAX_HEIGHT}），而 Create 储罐可以搭得更高，因此在交给基类
 *       转换之前先拦掉超尺寸的储罐；</li>
 *   <li><b>流体搬运</b>：基类的 {@code applyFluidStrategy} 只在「转换后的 BE 是
 *       {@code SynthesisTankBlockEntity}」分支里被调用，而 {@link ReactorBlockEntity} 继承的是
 *       Create 的 {@code KineticBlockEntity}，不在该分支内。所以这里在转换前手动抄一份储罐流体，
 *       转换后再灌进反应器控制器的输入罐（默认策略：流体留在控制器），避免玩家辛苦灌满的
 *       储罐在转换瞬间被清空。</li>
 * </ol>
 *
 * <p>传动轴不再插在反应器上（{@link ReactorBlock#hasShaftTowards} 恒 {@code false}），
 * 转速改由外挂的加压阀接入（s3 节点 A2）。
 */
public class ReactorControllerItem extends AbstractTankControllerItem {

    public ReactorControllerItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    protected DeferredBlock<? extends Block> getTargetBlock() {
        return SynthesisBlocks.REACTOR;
    }

    @Override
    protected int getMinHeight() {
        // 1×1×1 就是旧版单方块反应器，旧存档兼容
        return 1;
    }

    @Override
    public @NotNull InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        // 客户端交回基类（基类在客户端直接返回 SUCCESS，不做任何世界修改）
        if (level.isClientSide()) {
            return super.useOn(context);
        }

        BlockEntity clicked = level.getBlockEntity(context.getClickedPos());
        if (!(clicked instanceof FluidTankBlockEntity tankBE)) {
            return super.useOn(context);
        }
        FluidTankBlockEntity tankController = tankBE.getControllerBE();
        if (tankController == null) {
            return super.useOn(context);
        }

        // 1) 尺寸校验：反应器上限 宽 MAX_WIDTH × 高 MAX_HEIGHT（Create 储罐允许更高）
        int width = tankController.getWidth();
        int height = tankController.getHeight();
        if (width > ReactorBlockEntity.MAX_WIDTH) {
            sendActionBar(context.getPlayer(),
                    Component.translatable("info.synthesis.reactor.too_wide", ReactorBlockEntity.MAX_WIDTH)
                            .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (height > ReactorBlockEntity.MAX_HEIGHT) {
            sendActionBar(context.getPlayer(),
                    Component.translatable("info.synthesis.reactor.too_tall", ReactorBlockEntity.MAX_HEIGHT)
                            .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 2) 转换前抄一份储罐流体（基类会对反应器跳过 applyFluidStrategy，见类注释）
        BlockPos controllerPos = tankController.getBlockPos();
        FluidStack preserved = readTankFluid(level, controllerPos);

        // 3) 交给基类做真正的替换（逐格替换 + 每格消耗 1 个控制器）
        InteractionResult result = super.useOn(context);
        if (result != InteractionResult.SUCCESS) {
            return result;
        }

        BlockEntity converted = level.getBlockEntity(controllerPos);
        if (!(converted instanceof ReactorBlockEntity reactor)) {
            return result;
        }

        // 4) 让多方块立即成形（等价于 Create 储罐的「即时 updateConnectivity」）：
        //    不先成形的话，此刻还是一堆 1×1×1，输入罐容量只有单格容量，大储罐的流体会被截断。
        if (width > 1 || height > 1) {
            ConnectivityHandler.formMulti(reactor);
        }

        // 5) 灌回流体：默认策略 —— 流体留在控制器（反应器输入罐，按流体种类自动分罐）
        if (!preserved.isEmpty()) {
            reactor.getFluidHandler().fill(preserved, IFluidHandler.FluidAction.EXECUTE);
        }
        return result;
    }

    /** 读取储罐控制器里的流体（空则返回 {@link FluidStack#EMPTY}）。 */
    private static FluidStack readTankFluid(Level level, BlockPos controllerPos) {
        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, controllerPos, null);
        if (handler == null || handler.getTanks() == 0) {
            return FluidStack.EMPTY;
        }
        return handler.getFluidInTank(0).copy();
    }

    private static void sendActionBar(Player player, Component message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundSetActionBarTextPacket(message));
        }
    }
}
