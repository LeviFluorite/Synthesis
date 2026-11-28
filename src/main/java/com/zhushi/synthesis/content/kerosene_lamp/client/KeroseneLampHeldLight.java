package com.zhushi.synthesis.content.kerosene_lamp.client;

import com.zhushi.synthesis.SynthesisMod;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockItem;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 手持煤油灯的客户端动态光源（1.1.6 #19）。
 *
 * <p>服务端的方块灯用 {@code minecraft:light} 提供光照；但灯被拆下来变成物品拿在手里后，
 * 物品没有方块实体、不会发光，所以这里在<b>客户端 tick</b> 里检测主手/副手是否拿着
 * 「已点亮且还有油」的煤油灯，在玩家脚边动态放置一颗客户端 {@code minecraft:light}，并随时把旧的那颗删掉。</p>
 *
 * <p><b>只在客户端执行</b>：{@code ClientLevel.setBlock} 改的是客户端本地世界，不会发给服务端，
 * 也不影响任何人的服务端方块状态；玩家走得离该格远了、切换物品、熄灭/空灯、换维度/退出世界时
 * 都会把上一颗光删掉（见 {@link #apply} / {@link #removeTracked} / {@link #forget}）。</p>
 *
 * <p>几个刻意的取舍：</p>
 * <ul>
 *   <li>光放在<b>脚所在格</b>（其次眼睛/头顶/水平四邻）而不是眼高——贴地放，地面/桌面的照亮范围最大；</li>
 *   <li>如果目标格本来就有 {@code minecraft:light}（多半是旁边真的有方块灯自己放的光），
 *       <b>不覆盖、不认领</b>，避免把服务端灯的光在客户端误删；</li>
 *   <li>只处理本地玩家（{@code Minecraft#player}），别的玩家手里的灯不会在本客户端发光——这是纯客户端方案的固有限制。</li>
 * </ul>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class KeroseneLampHeldLight {

    /** 客户端动态光源刷新间隔：2 tick 一次（10 次/秒），兼顾跟手与开销 */
    private static final int UPDATE_INTERVAL = 2;

    private static int tickCounter;

    /** 当前放置光源所在的客户端世界（换维度/重连时用来识别旧世界，旧世界的记录直接丢弃） */
    @Nullable
    private static ClientLevel trackedLevel;
    /** 当前由我们放置的光源位置 */
    @Nullable
    private static BlockPos trackedPos;
    private static int trackedLightLevel;
    /** 光源是否真的是我们放的：目标格原本就有 light 时为 false，清理时不能删 */
    private static boolean trackedOwned;

    private KeroseneLampHeldLight() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Player player = minecraft.player;

        if (level == null || player == null) {
            // 退出世界 / 世界还在加载：旧世界已经没了，只清记录
            forget();
            return;
        }
        if (level != trackedLevel) {
            // 换维度 / 重连：旧世界的记录作废（旧 ClientLevel 已被丢弃，无法也无需再删方块）
            trackedLevel = level;
            trackedPos = null;
            trackedOwned = false;
            trackedLightLevel = 0;
        }

        if (++tickCounter < UPDATE_INTERVAL) return;
        tickCounter = 0;

        int desired = desiredLightLevel(player, level);
        BlockPos target = desired > 0 ? findClientLightPos(level, player) : null;
        apply(level, target, desired);
    }

    // ========== 判定：手里是不是「点亮的煤油灯」 ==========

    /** 主手优先、其次副手；返回该手持灯应有的光照等级（0 = 不发光）。 */
    private static int desiredLightLevel(Player player, ClientLevel level) {
        int mainHand = heldLampLightLevel(player.getMainHandItem(), level);
        if (mainHand > 0) return mainHand;
        return heldLampLightLevel(player.getOffhandItem(), level);
    }

    private static int heldLampLightLevel(ItemStack stack, ClientLevel level) {
        if (stack.isEmpty() || !(stack.getItem() instanceof KeroseneLampBlockItem)) return 0;
        if (!KeroseneLampBlockItem.isLit(stack)) return 0;
        FluidStack fluid = KeroseneLampBlockItem.getLampFluid(stack, level.registryAccess());
        return KeroseneLampLight.levelFor(fluid, true);
    }

    // ========== 位置：贴地优先 ==========

    @Nullable
    private static BlockPos findClientLightPos(ClientLevel level, Player player) {
        BlockPos feet = player.blockPosition();
        net.minecraft.world.phys.Vec3 eyePosition = player.getEyePosition();
        BlockPos eye = BlockPos.containing(eyePosition.x, eyePosition.y, eyePosition.z);

        List<BlockPos> candidates = new ArrayList<>(8);
        candidates.add(feet);            // 贴地：地面/桌面照得最远
        candidates.add(eye);             // 眼所在格（一般和头同格）
        candidates.add(eye.above());     // 头顶
        candidates.add(feet.above());    // 身上
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            candidates.add(feet.relative(direction));  // 脚边四邻
        }

        for (BlockPos candidate : candidates) {
            if (!level.isLoaded(candidate)) continue;
            if (level.getBlockState(candidate).isAir()) return candidate;
        }
        return null;
    }

    // ========== 放置 / 更新 / 清理 ==========

    private static void apply(ClientLevel level, @Nullable BlockPos target, int desired) {
        if (target == null || desired <= 0) {
            removeTracked(level);
            return;
        }

        if (target.equals(trackedPos)) {
            BlockState state = level.getBlockState(target);
            if (!trackedOwned) {
                // 这格当初是服务端灯自己放的 light（或别的来源）：不覆盖、不认领
                if (state.is(Blocks.LIGHT)) return;
                // 他人的光没了（比如那盏灯熄了）：丢掉记录，继续走下面的重建逻辑
                trackedPos = null;
                trackedLightLevel = 0;
            } else if (state.is(Blocks.LIGHT)
                    && state.getValue(LightBlock.LEVEL) == trackedLightLevel) {
                if (trackedLightLevel == desired) return;
                level.setBlock(target, state.setValue(LightBlock.LEVEL, desired), 3);
                trackedLightLevel = desired;
                return;
            } else {
                // 我们的光源格被别的方块覆盖了（服务器方块更新等）：丢掉记录，下一轮重建
                trackedPos = null;
                trackedOwned = false;
                trackedLightLevel = 0;
            }
        }

        removeTracked(level);

        BlockState state = level.getBlockState(target);
        if (state.is(Blocks.LIGHT)) {
            // 目标格已有光：可能是服务端方块灯放的，保持原样、不认领
            trackedPos = target.immutable();
            trackedOwned = false;
            trackedLightLevel = 0;
            return;
        }
        if (!state.isAir()) return;

        level.setBlock(target, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, desired), 3);
        trackedPos = target.immutable();
        trackedOwned = true;
        trackedLightLevel = desired;
    }

    /** 删掉我们上一轮放的那颗客户端 light（只删「位置 + 等级都对得上、且确实是我们放的」）。 */
    private static void removeTracked(ClientLevel level) {
        if (trackedPos != null && trackedOwned) {
            BlockState state = level.getBlockState(trackedPos);
            if (state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == trackedLightLevel) {
                level.setBlock(trackedPos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        trackedPos = null;
        trackedOwned = false;
        trackedLightLevel = 0;
    }

    /** 换世界/退出世界：旧世界已不可达，只清记录。 */
    private static void forget() {
        trackedLevel = null;
        trackedPos = null;
        trackedOwned = false;
        trackedLightLevel = 0;
    }
}
