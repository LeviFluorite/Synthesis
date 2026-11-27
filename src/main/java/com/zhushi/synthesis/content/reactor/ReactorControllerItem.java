package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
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
 * 工业反应釜激活物品 —— 手持它右键任意一格 <b>Create 普通流体储罐</b>，
 * 整座储罐（宽 1..3 × 高 1..8）被<b>就地激活</b>为工业反应釜。
 *
 * <p><b>绝不替换任何方块</b>（区别于分馏塔 / 液化器共用的
 * {@code AbstractTankControllerItem}）：储罐保持 Create 原样（连续纹理 / 窗户 / 流体能力全部原生），
 * 只是在该结构 controller 的 {@code FluidTankBlockEntity} 上挂一份
 * {@link ReactorData}（见 {@code ReactorDataHolder}）。
 *
 * <p>消耗规则：<b>每格消耗 1 个控制器</b>（创造模式不消耗），与多方块替换方案一致；
 * 数量不足则原地失败并提示，不会出现「激活了一半」的中间态。
 *
 * <p>激活成功后：
 * <ul>
 *   <li>结构速度来自外挂的加压阀（{@link PressureValveBlockEntity} 向控制器上报）；</li>
 *   <li>输入流体 / 产物从包装后的储罐流体能力进出（2 输入 + 2 产物罐）；</li>
 *   <li>物品输入 / 催化剂 / 产物走 3 槽物品能力（{@code SynthesisMod} 注册给 FLUID_TANK）。</li>
 * </ul>
 */
public class ReactorControllerItem extends Item {

    /** 提示文案暂用字面量：本次改动边界不含 lang 文件，正式 i18n 键待后续补齐。 */
    private static final String MSG_ALREADY_ACTIVE =
            "该储罐已是工业反应釜 / This fluid tank is already an industrial reaction kettle";
    private static final String MSG_NOT_ENOUGH =
            "控制器不足：需要 %s 个 / Not enough Reactor Controllers: need %s";
    private static final String MSG_ACTIVATED =
            "工业反应釜已激活（%s 格）/ Industrial reaction kettle activated (%s blocks)";

    public ReactorControllerItem(Item.Properties properties) {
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
        if (width < 1 || height < 1) return InteractionResult.PASS;

        // 1) 尺寸校验：工业反应釜 宽 ≤3 / 高 ≤8
        if (width > ReactorData.MAX_WIDTH) {
            sendActionBar(player, Component.translatable("info.synthesis.reactor.too_wide", ReactorData.MAX_WIDTH)
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (height > ReactorData.MAX_HEIGHT) {
            sendActionBar(player, Component.translatable("info.synthesis.reactor.too_tall", ReactorData.MAX_HEIGHT)
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 2) 已激活过：不重复挂数据、不消耗物品
        if (!(controller instanceof ReactorDataHolder holder)) return InteractionResult.FAIL;
        ReactorData existing = holder.synthesis$getReactorData();
        if (existing != null && existing.isActive()) {
            sendActionBar(player, Component.literal(MSG_ALREADY_ACTIVE).withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 3) 每格 1 个控制器：数量不足不激活
        int blocks = width * width * height;
        ItemStack stack = context.getItemInHand();
        if (!player.isCreative() && stack.getCount() < blocks) {
            sendActionBar(player, Component.literal(String.format(MSG_NOT_ENOUGH, blocks, blocks))
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        // 4) 激活：只写反应数据（ReactorData 内部完成容量对齐 + 能力刷新），不 setBlock
        holder.synthesis$activateReactor(width, height);

        // 5) 消耗控制器（创造模式不消耗）
        if (!player.isCreative()) {
            stack.shrink(blocks);
        }

        BlockPos controllerPos = controller.getBlockPos();
        level.playSound(null, controllerPos, SoundEvents.WIND_CHARGE_BURST.value(),
                SoundSource.BLOCKS, 0.6f, 0.9f);
        sendActionBar(player, Component.literal(String.format(MSG_ACTIVATED, blocks, blocks))
                .withStyle(ChatFormatting.GREEN));
        return InteractionResult.SUCCESS;
    }

    private static void sendActionBar(Player player, Component message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundSetActionBarTextPacket(message));
        }
    }
}
