package com.zhushi.synthesis.content.liquefier;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.content.liquefier.column.LiquefierData;
import com.zhushi.synthesis.content.liquefier.column.LiquefierDataHolder;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;

/**
 * 液化精馏柱激活物品 —— 手持它右键任意一格 <b>Create 普通流体储罐</b>，
 * 整座储罐（宽 1..3 × 高 2..8）被<b>就地激活</b>为多层液化精馏柱。
 *
 * <p><b>绝不替换任何方块</b>（1.1.0 起与工业反应釜同一路径）：储罐保持 Create 原样
 * （连续纹理 / 窗户 / 流体能力全部原生），只是在该结构 controller 的
 * {@code FluidTankBlockEntity} 上挂一份 {@link LiquefierData}（见 {@link LiquefierDataHolder}），
 * 由 Mixin 按「方块相对 controller 的 Y 偏移」把每一格储罐的流体能力换成分层罐。
 *
 * <p>改造前的行为（把储罐逐格替换成 {@code synthesis:liquefier_tank}、每格消耗 1 个控制器）
 * 已经废弃；旧方块 {@code liquefier_tank} 仍保留注册，老存档里已转换的塔照常工作。
 *
 * <p>消耗规则：<b>整座结构固定消耗 1 个控制器</b>（创造模式不消耗，与结构大小无关）。
 * 激活是一次性事务（先校验、再写数据、最后扣 1 个），不会出现「激活了一半」的中间态。
 */
public class LiquefierControllerItem extends Item {

    /** 激活整座结构固定消耗的控制器数量（与储罐格数无关）。 */
    private static final int CONTROLLER_COST = 1;

    /** 提示文案暂用字面量：本次改动边界不含 lang 文件，正式 i18n 键待后续补齐。 */
    private static final String MSG_ALREADY_ACTIVE =
            "该储罐已是液化精馏柱 / This fluid tank is already a liquefaction rectification column";
    private static final String MSG_ACTIVATED =
            "液化精馏柱已激活（%s 层，消耗 1 个控制器） / "
                    + "Liquefaction column activated (%s layers, consumed 1 controller)";
    private static final String MSG_TOO_WIDE =
            "液化精馏柱最多 %s 格宽！ / The liquefaction column can be at most %s blocks wide!";
    private static final String MSG_REACTOR_CONFLICT =
            "该储罐已是工业反应釜，不能再改成液化精馏柱 / "
                    + "This fluid tank is already an industrial reaction kettle";

    public LiquefierControllerItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        // 客户端不做任何世界修改（只挥手）；服务端返回 SUCCESS 后客户端会正常播放动作
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;

        BlockEntity clicked = level.getBlockEntity(context.getClickedPos());
        if (!(clicked instanceof FluidTankBlockEntity tankBE)) return InteractionResult.PASS;
        // 只认 Create 普通流体储罐（排除创意储罐等衍生方块）
        if (!AllBlocks.FLUID_TANK.has(tankBE.getBlockState())) return InteractionResult.PASS;

        FluidTankBlockEntity controller = tankBE.getControllerBE();
        if (controller == null) return InteractionResult.PASS;

        int width = controller.getWidth();
        int height = controller.getHeight();
        if (width < 1 || height < LiquefierData.MIN_HEIGHT) {
            // 至少 2 层：一层进气 + 一层冷凝
            sendActionBar(player, Component.translatable("info.synthesis.liquefier.too_short",
                    LiquefierData.MIN_HEIGHT).withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (width > LiquefierData.MAX_WIDTH) {
            sendActionBar(player, Component.literal(String.format(MSG_TOO_WIDE, LiquefierData.MAX_WIDTH))
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (height > LiquefierData.MAX_HEIGHT) {
            sendActionBar(player, Component.translatable("info.synthesis.liquefier.too_tall",
                    LiquefierData.MAX_HEIGHT).withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 两种数据互斥：同一座储罐不能同时是反应釜和精馏柱
        if (controller instanceof ReactorDataHolder reactorHolder) {
            ReactorData reactor = reactorHolder.synthesis$getReactorData();
            if (reactor != null && reactor.isActive()) {
                sendActionBar(player, Component.literal(MSG_REACTOR_CONFLICT).withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
        }
        if (!(controller instanceof LiquefierDataHolder holder)) return InteractionResult.FAIL;

        // 已激活过：不重复挂数据、不消耗物品
        LiquefierData existing = holder.synthesis$getLiquefierData();
        if (existing != null && existing.isActive()) {
            sendActionBar(player, Component.literal(MSG_ALREADY_ACTIVE).withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 激活：只写精馏柱数据（层罐 + 能力刷新），不 setBlock
        holder.synthesis$activateLiquefier(width, height);

        // 消耗控制器：整座结构固定 1 个（创造模式不消耗；不再按格数扣）
        if (!player.isCreative()) {
            ItemStack stack = context.getItemInHand();
            stack.shrink(CONTROLLER_COST);
        }

        BlockPos controllerPos = controller.getBlockPos();
        level.playSound(null, controllerPos, SoundEvents.WIND_CHARGE_BURST.value(),
                SoundSource.BLOCKS, 0.6f, 0.9f);
        sendActionBar(player, Component.literal(String.format(MSG_ACTIVATED, height, height))
                .withStyle(ChatFormatting.GREEN));
        return InteractionResult.SUCCESS;
    }

    private static void sendActionBar(Player player, Component message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundSetActionBarTextPacket(message));
        }
    }
}
