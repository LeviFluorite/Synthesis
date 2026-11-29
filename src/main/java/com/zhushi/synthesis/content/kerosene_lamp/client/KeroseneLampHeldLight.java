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
 * 手持煤油灯的客户端动态光源（1.1.6 #19 引入，1.1.7 #23 修闪烁）。
 *
 * <p>服务端的方块灯用 {@code minecraft:light} 提供光照；但灯被拆下来变成物品拿在手里后，
 * 物品没有方块实体、不会发光，所以这里在<b>客户端 tick</b> 里检测主手/副手是否拿着
 * 「已点亮且还有油」的煤油灯，在玩家身边动态放置一颗客户端 {@code minecraft:light}。</p>
 *
 * <p><b>#23「手持灯光一闪一闪」的两个根因（都已在此修掉）：</b></p>
 * <ol>
 *   <li><b>选格把自己上一轮的光当成「被占用」</b>：旧版只认 {@code isAir()} 的格子，
 *       于是放好光后「脚所在格」里是 {@code LIGHT} 而不是空气，下一轮目标被挤到「眼所在格」；
 *       删掉脚格的光后脚格又变回空气，目标再挤回脚格 —— 每 2 tick 在脚/眼两格之间来回搬家，
 *       等于 5 次/秒的位置闪烁；</li>
 *   <li><b>换格时先删后放</b>：旧版先 {@code removeTracked}（删旧光）再放新光，
 *       同一 tick 内存在「旧光已删、新光未放」的空档，客户端光照引擎会先看到一块变暗再变亮。</li>
 * </ol>
 *
 * <p><b>现在的不变量（每次刷新只做以下之一）：</b></p>
 * <ul>
 *   <li>位置和等级都没变 → <b>一个方块更新都不发</b>（{@link #apply} 直接 return）；</li>
 *   <li>只有等级变（液量跨档）→ 同格 {@code setBlock} 直接覆盖新等级，<b>不删</b>；</li>
 *   <li>只有位置变（玩家真的挪了格、或当前格被别的东西占了）→ <b>先放新光，再删旧光</b>；</li>
 *   <li>选格用<b>固定优先级</b>（脚 → 眼 → 头顶 → 身上 → 脚边四邻），且<b>自己上一轮放的那颗
 *       light 仍算该格可用</b>——所以站定不动时目标格恒定，只有当前格失效（被别的方块占了 /
 *       区块卸载）或玩家位置真的变了才会换格；</li>
 *   <li>换手 / 熄灭 / 空油 / 换维度 / 退出世界 → 删掉自己那颗光（{@link #removeTracked} /
 *       {@link #forget}）。</li>
 * </ul>
 *
 * <p><b>只在客户端执行</b>：{@code ClientLevel.setBlock} 改的是客户端本地世界，不会发给服务端。
 * 也正因如此，客户端方块被服务端数据覆盖（例如玩家在脚下放了方块、区块重载）后，
 * 下一轮会检测到并原地补回或换格。</p>
 *
 * <p>几个刻意的取舍：</p>
 * <ul>
 *   <li>光放在<b>脚所在格</b>（其次眼睛/头顶/水平四邻）而不是眼高——贴地放，地面/桌面的照亮范围最大；</li>
 *   <li>只在目标格是<b>空气</b>时才放；如果那一格已经有别的方块（包括别人放的光），不覆盖，换下一格；</li>
 *   <li>只处理本地玩家（{@code Minecraft#player}），别的玩家手里的灯不会在本客户端发光——纯客户端方案的固有限制。</li>
 * </ul>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class KeroseneLampHeldLight {

    /** 客户端动态光源刷新间隔：2 tick 一次（10 次/秒），兼顾跟手与开销；内容没变时不会产生任何方块更新 */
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
            clearTracking();
        }

        if (++tickCounter < UPDATE_INTERVAL) return;
        tickCounter = 0;

        // 开光影且 Iris 手持光源真的接上了，才停掉客户端 light 方块（避免双重打光）。
        // 1.1.25 的 bug：这里没检查 handLightActive()，Iris 通路实际没接上时光照兜底却被关掉 → 完全没光
        if (com.zhushi.synthesis.client.IrisIntegrationState.handLightActive()
                && com.zhushi.synthesis.client.IrisShaderState.isShaderPackInUse()) {
            removeTracked(level);
            return;
        }

        int desired = desiredLightLevel(player, level);
        if (desired <= 0) {
            // 换手 / 熄灭 / 空油：删掉我们放的光
            removeTracked(level);
            return;
        }
        BlockPos target = resolveTarget(level, player);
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

    // ========== 位置：固定优先级 + 贴地优先 ==========

    /**
     * 选出这一轮光源应该在哪一格；只有当前格真的不能用了才会换格。
     *
     * <p>优先级固定为：脚所在格 → 眼所在格 → 头顶 → 身上 → 脚边四邻（北/东/南/西）。
     * 与前两版的关键区别：<b>候选格如果是「我们上一轮自己放的那颗 light」，视为可用</b>。
     * 否则它会因为不再是空气而被跳过，导致目标在脚格和眼格之间来回跳（#23 闪烁根因）。</p>
     */
    @Nullable
    private static BlockPos resolveTarget(ClientLevel level, Player player) {
        for (BlockPos candidate : candidates(player)) {
            if (!level.isLoaded(candidate)) continue;
            BlockState state = level.getBlockState(candidate);
            if (state.isAir()) return candidate;
            // 不是空气，但可能就是我们自己上一轮放的光：那这格仍然可用，不能因此把目标挤到下一格
            if (isOurLight(candidate, state)) return candidate;
        }
        return null;
    }

    /** 固定顺序的候选格列表（不依赖集合/哈希顺序，保证每次刷新结果一致）。 */
    private static List<BlockPos> candidates(Player player) {
        BlockPos feet = player.blockPosition();
        BlockPos eye = BlockPos.containing(player.getEyePosition());

        List<BlockPos> candidates = new ArrayList<>(8);
        candidates.add(feet);            // 贴地：地面/桌面照得最远
        candidates.add(eye);             // 眼所在格（一般是脚上一格）
        candidates.add(eye.above());     // 头顶
        candidates.add(feet.above());    // 身上
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            candidates.add(feet.relative(direction));  // 脚边四邻
        }
        return candidates;
    }

    /** 这一格是不是「我们上一轮自己放的、且仍登记在案」的光源格。 */
    private static boolean isOurLight(BlockPos pos, BlockState state) {
        return trackedOwned && pos.equals(trackedPos) && state.is(Blocks.LIGHT);
    }

    // ========== 放置 / 更新 / 清理 ==========

    /**
     * 把客户端光源收敛到「目标格 + 目标等级」。位置/等级都没变时不做任何方块更新。
     */
    private static void apply(ClientLevel level, @Nullable BlockPos target, int desired) {
        if (target == null) {
            removeTracked(level);
            return;
        }

        // —— A. 位置没变：同格处理，绝不先删后放 ——
        if (target.equals(trackedPos) && trackedOwned) {
            BlockState state = level.getBlockState(target);
            if (state.is(Blocks.LIGHT)) {
                if (state.getValue(LightBlock.LEVEL) == desired) {
                    // 位置 + 等级都没变 → 完全不动（#23 的核心要求：不发任何 setBlock）
                    return;
                }
                // 只有等级变：同格 setBlock 覆盖，客户端光照引擎看不到「空档」
                level.setBlock(target, lightState(desired), 3);
                trackedLightLevel = desired;
                return;
            }
            if (state.isAir()) {
                // 我们的光被外部清掉了（区块重载 / 客户端数据被覆盖）：原地补回，不动位置
                level.setBlock(target, lightState(desired), 3);
                trackedLightLevel = desired;
                return;
            }
            // 被别的方块占了（极罕见）：丢掉记录，下面按换格流程处理
            clearTracking();
        }

        // —— B. 换格：先放新光，再删旧光（同 tick 内不出现「旧光已删、新光未放」的空档）——
        if (!level.getBlockState(target).isAir()) {
            // 目标格不是空气（不该发生：resolveTarget 只返回空气格或我们自己的光格）：
            // 本 tick 宁可什么都不动，下个 tick 重新选格
            return;
        }

        BlockPos oldPos = trackedPos;
        int oldLevel = trackedLightLevel;
        boolean oldOwned = trackedOwned;

        level.setBlock(target, lightState(desired), 3);   // ① 先放新光
        trackedPos = target.immutable();
        trackedOwned = true;
        trackedLightLevel = desired;

        if (oldOwned && oldPos != null && !oldPos.equals(target)) {
            removeOwnedLight(level, oldPos, oldLevel);     // ② 再删旧光
        }
    }

    /** 删掉我们上一轮放的那颗客户端 light，并清空记录（换手 / 熄灭 / 空油时用）。 */
    private static void removeTracked(ClientLevel level) {
        if (trackedOwned && trackedPos != null) {
            removeOwnedLight(level, trackedPos, trackedLightLevel);
        }
        clearTracking();
    }

    /** 只删「位置 + 等级都对得上、且确实是我们放的」那颗 light，绝不碰现场别的光。 */
    private static void removeOwnedLight(ClientLevel level, BlockPos pos, int lightLevel) {
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == lightLevel) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static BlockState lightState(int level) {
        return Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, level);
    }

    private static void clearTracking() {
        trackedPos = null;
        trackedOwned = false;
        trackedLightLevel = 0;
    }

    /** 换世界/退出世界：旧世界已不可达，只清记录。 */
    private static void forget() {
        trackedLevel = null;
        clearTracking();
    }
}
