package com.zhushi.synthesis.content.syringe;

import com.simibubi.create.content.fluids.potion.PotionFluid;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

import java.util.List;

/**
 * 注射器 —— 手持式<b>通用流体</b>注射工具（{@code synthesis:syringe}）。
 *
 * <p>数据模型（见 {@code docs/syringe-fluid.md} §2）：</p>
 * <ul>
 *   <li>{@code synthesis:syringe_fluid}：{@link net.minecraft.core.component.DataComponentType}&lt;{@link SimpleFluidContent}&gt;，
 *       载荷是一个完整的 {@link FluidStack}（流体 + 量 + 组件补丁），量 ∈ [1, 250]；空针<b>没有</b>该组件。</li>
 *   <li>旧存档（1.0.68 及以前）的 {@link DataComponents#POTION_CONTENTS} + {@code CUSTOM_DATA.PotionAmount}
 *       只用于<b>惰性迁移</b>（§10），迁移后两个旧键都会被删掉。</li>
 * </ul>
 *
 * <p>交互：针里有流体时右键自己/生物注射（药水：时长 ×1.5、等级 +1；牛奶：清除全部效果；其它：只消耗），
 * 随后清空回到空针；空针时若另一只手拿着药水瓶，则把整瓶药水（250 mB）抽进针里；
 * 右键储罐等任何流体容器方块，会从容器里抽 250 mB 灌进针里（{@link SyringeTankFilling}）。</p>
 */
public class SyringeItem extends Item {

    /** 容量：250 mB，恰好等于 Create 的一瓶药水（1 瓶 = 1 满针）。 */
    public static final int CAPACITY = 250;

    /** 旧存档（1.0.68 及以前）在 CUSTOM_DATA 里用的量键，仅用于迁移（§10）。 */
    public static final String LEGACY_AMOUNT_KEY = "PotionAmount";

    public SyringeItem(Properties properties) {
        super(properties);
    }

    // ==================== 组件读写（§4.1）====================

    /**
     * 读针内流体。<b>只读</b>：新组件不存在时用旧存档的 {@link DataComponents#POTION_CONTENTS} 现算一份返回，
     * 但<b>不写回</b> —— 渲染 / tooltip 这类可能跑在客户端只读路径上的代码可以安全调用（§10.1）。
     *
     * @return 针内流体的副本（可能带组件补丁）；空针返回 {@link FluidStack#EMPTY}
     */
    public static FluidStack getFluid(ItemStack stack) {
        SimpleFluidContent content = stack.get(SyringeFluidComponents.SYRINGE_FLUID.get());
        if (content != null && !content.isEmpty()) {
            return content.copy();
        }
        return convertLegacy(stack);        // 旧存档，见 §10
    }

    /** 针内流体的量（mB）；空针为 0。 */
    public static int getAmount(ItemStack stack) {
        return getFluid(stack).getAmount();
    }

    /** 是否有流体（可注射）。 */
    public static boolean isCharged(ItemStack stack) {
        return !getFluid(stack).isEmpty();
    }

    /**
     * 写入流体：量 clamp 到 [1, {@link #CAPACITY}]；空栈 / amount &lt;= 0 等价于 {@link #clear(ItemStack)}。
     *
     * <p>必须用 {@link SimpleFluidContent#copyOf(FluidStack)}（它把 {@code FluidStack} 深拷成不可变载体），
     * 写回时顺手清掉旧存档的量键 —— 迁移完成后物品上不能同时留着旧数据。</p>
     */
    public static void setFluid(ItemStack stack, FluidStack fluid) {
        if (fluid == null || fluid.isEmpty() || fluid.getAmount() <= 0) {
            clear(stack);
            return;
        }
        FluidStack clamped = fluid.copy();
        clamped.setAmount(Mth.clamp(clamped.getAmount(), 0, CAPACITY));
        if (clamped.isEmpty()) {
            clear(stack);
            return;
        }
        stack.set(SyringeFluidComponents.SYRINGE_FLUID.get(), SimpleFluidContent.copyOf(clamped));
        removeLegacyKeys(stack);
    }

    /** 变回空针：删新组件 + 删旧组件 / 旧键（旧存档里残留的两个键也一并清掉，§4.1）。 */
    public static void clear(ItemStack stack) {
        stack.remove(SyringeFluidComponents.SYRINGE_FLUID.get());
        stack.remove(DataComponents.POTION_CONTENTS);
        removeLegacyKeys(stack);
    }

    /** 只删 {@code CUSTOM_DATA.PotionAmount} 这个键；CUSTOM_DATA 被删空时整个移除（不留空的 {@code {}}）。 */
    private static void removeLegacyKeys(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(LEGACY_AMOUNT_KEY)) {
            return;
        }
        tag.remove(LEGACY_AMOUNT_KEY);
        if (tag.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
    }

    // ==================== 旧存档迁移（§10）====================

    /** 旧存档的"量"：CUSTOM_DATA 的 {@code PotionAmount}；没有该键就按满针算（§10.2）。 */
    private static int legacyAmount(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return CAPACITY;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(LEGACY_AMOUNT_KEY)) {
            return CAPACITY;
        }
        return Math.max(1, tag.getInt(LEGACY_AMOUNT_KEY));
    }

    /** 纯转换，不写回：旧 {@code POTION_CONTENTS} → [1,250] mB 的 {@code create:potion} 流体（§10.2）。 */
    private static FluidStack convertLegacy(ItemStack stack) {
        PotionContents legacy = stack.get(DataComponents.POTION_CONTENTS);
        if (legacy == null || !legacy.hasEffects()) {
            return FluidStack.EMPTY;        // 旧版"无效药水"的空针
        }
        return PotionFluid.of(Mth.clamp(legacyAmount(stack), 1, CAPACITY),
                legacy, PotionFluid.BottleType.REGULAR);
    }

    /**
     * 惰性迁移：把旧组件换成新组件并删掉旧键（§10.2）。
     * <b>只能服务端调用</b>（写回会改栈，客户端调用会污染影子栈）。
     *
     * @return 是否发生了迁移（调用方可用来判断要不要 setChanged / markDirty）
     */
    public static boolean migrateLegacy(ItemStack stack) {
        if (stack.get(SyringeFluidComponents.SYRINGE_FLUID.get()) != null) {
            return false;                   // 已经是新格式
        }
        if (stack.get(DataComponents.POTION_CONTENTS) == null) {
            return false;                   // 本来就空
        }
        FluidStack converted = convertLegacy(stack);   // 用旧数据算
        if (!converted.isEmpty()) {
            stack.set(SyringeFluidComponents.SYRINGE_FLUID.get(), SimpleFluidContent.copyOf(converted));
        }
        stack.remove(DataComponents.POTION_CONTENTS);
        removeLegacyKeys(stack);
        return true;
    }

    /** 服务端 tick：进游戏第一次拿到针就迁移，不用等到右键（§10.2）。 */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide) {
            migrateLegacy(stack);
        }
    }

    // ==================== 交互（§6）====================

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            migrateLegacy(stack);           // §10：第一次交互时把旧存档改成新组件
        }
        FluidStack fluid = getFluid(stack);

        // 有流体 → 注射（注射后一律清空）
        if (!fluid.isEmpty()) {
            if (level.isClientSide) {
                return InteractionResultHolder.success(stack);   // 客户端只负责动作，真正注射在服务端
            }
            injectLiving(level, player, player, stack, fluid);
            return InteractionResultHolder.success(stack);
        }

        // 空针 + 另一只手的药水瓶 → 抽药（药水瓶在主手的那条路径由 SyringeBottleFilling 抢先拦截）
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack off = player.getItemInHand(other);
        if (SyringeBottleFilling.isPotionBottle(off)) {
            PotionContents contents = off.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            if (contents.hasEffects()) {
                if (!level.isClientSide) {
                    // 一瓶 = 250 mB = 满针；保留药水的组件补丁（颜色 / 效果都靠它）
                    setFluid(stack, PotionFluid.of(CAPACITY, contents, PotionFluid.BottleType.REGULAR));
                    SyringeBottleFilling.consumeBottle(player, off, other);
                    player.playSound(SoundEvents.BOTTLE_FILL, 0.8F, 1.2F);
                }
                return InteractionResultHolder.success(stack);
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    /**
     * 右键生物的分流：
     * <ul>
     *   <li><b>潜行 + 右键</b>（潜行键默认 Shift，可在「选项 → 控制」里自行改键）→ 把针内流体注给该生物；</li>
     *   <li><b>单纯右键</b> → 仍然给<b>自己</b>注射（准星恰好停在生物身上也一样）。</li>
     * </ul>
     * 两条路规则完全一致（药水 ×1.5/等级+1、牛奶清效果、其它仅消耗），注射后清空并给冷却。
     */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        FluidStack fluid = getFluid(stack);
        if (fluid.isEmpty()) {
            return InteractionResult.PASS;
        }
        LivingEntity receiver = player.isShiftKeyDown() ? target : player;
        if (player.level().isClientSide) {
            return InteractionResult.SUCCESS;   // 实际注射只在服务端做
        }
        injectLiving(player.level(), player, receiver, stack, fluid);
        return InteractionResult.SUCCESS;
    }

    /**
     * 服务端注射（§6.1 分派表 / §6.3），对自己与对生物完全同规则：
     * <ul>
     *   <li>{@code create:potion} → 逐条施加 {@code duration = max(1, ceil(d × 1.5))} / {@code amplifier = a + 1}；</li>
     *   <li>牛奶（按注册表 id 判定）→ {@link LivingEntity#removeAllEffects()}；</li>
     *   <li>其它任意流体 → 只消耗，不施加任何效果。</li>
     * </ul>
     * 注射后<b>一律</b>清空（创造模式也一样）并给注射者 20 tick 冷却。
     */
    private static void injectLiving(Level level, Player player, LivingEntity target, ItemStack syringe, FluidStack fluid) {
        if (isPotionFluid(fluid)) {
            PotionContents contents = fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            for (MobEffectInstance base : contents.getAllEffects()) {
                int duration = Math.max(1, (int) Math.ceil(base.getDuration() * 1.5D));
                int amplifier = base.getAmplifier() + 1;
                target.addEffect(new MobEffectInstance(base.getEffect(), duration, amplifier,
                        base.isAmbient(), base.isVisible(), base.showIcon()));
            }
            level.playSound(null, target.blockPosition(), SoundEvents.BOTTLE_EMPTY,
                    SoundSource.PLAYERS, 0.7F, 1.3F);
        } else if (isMilk(fluid)) {
            target.removeAllEffects();      // 与原版牛奶桶一致
            playFluidSound(level, target.blockPosition(), fluid, 0.8F, 1.0F);
        } else {
            // 其它流体：只消耗，不施加效果
            playFluidSound(level, target.blockPosition(), fluid, 0.8F, 1.0F);
        }

        clear(syringe);                                  // 一律清空（创造模式同样）
        player.getCooldowns().addCooldown(syringe.getItem(), 20);   // 1 秒冷却
    }

    /** 玩该流体自己的 {@code BUCKET_EMPTY} 音效；流体没定义时退回原版 {@link SoundEvents#BUCKET_EMPTY}。 */
    private static void playFluidSound(Level level, net.minecraft.core.BlockPos pos, FluidStack fluid, float volume, float pitch) {
        SoundEvent sound = fluid.getFluidType().getSound(fluid, SoundActions.BUCKET_EMPTY);   // 可能为 null
        level.playSound(null, pos,
                sound != null ? sound : SoundEvents.BUCKET_EMPTY,
                SoundSource.PLAYERS, volume, pitch);
    }

    /**
     * 是不是 Create 的药水流体：流体类型是 {@code PotionFluidType}（主判定），
     * 或流体自带 {@link DataComponents#POTION_CONTENTS} 组件（退路，防 Create 改内部类后 {@code instanceof} 失效）。
     */
    private static boolean isPotionFluid(FluidStack fluid) {
        return !fluid.isEmpty()
                && (fluid.getFluid().getFluidType() instanceof PotionFluid.PotionFluidType
                    || fluid.get(DataComponents.POTION_CONTENTS) != null);
    }

    /**
     * 牛奶：<b>只能按注册表 id 判</b>（§6.2）。
     * {@code NeoForgeMod.MILK} 只在别的 mod 调 {@code enableMilkFluid()} 时才注册，默认是 null，
     * 直接引用会 NPE —— 所以这里查 {@link BuiltInRegistries#FLUID} 的 key。
     */
    private static boolean isMilk(FluidStack fluid) {
        if (fluid.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid.getFluid());
        return id != null
                && id.getNamespace().equals("minecraft")
                && (id.getPath().equals("milk") || id.getPath().equals("flowing_milk"));
    }

    // ==================== Tooltip（§7）====================

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FluidStack fluid = getFluid(stack);

        // 用法提示（潜行键可改，所以文案只写「潜行」不写死 Shift）
        tooltip.add(Component.translatable("item.synthesis.syringe.usage")
                .withStyle(ChatFormatting.DARK_GRAY));

        if (fluid.isEmpty()) {
            tooltip.add(Component.translatable("item.synthesis.syringe.empty", 0, CAPACITY)
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        // 流体自己的显示名：FluidStack#getHoverName() → FluidType#getDescription(fluidStack)
        // 药水流体由 Create 的 PotionFluidType#getDescriptionId(FluidStack) 返回具体药水名
        tooltip.add(Component.translatable("item.synthesis.syringe.fluid",
                        fluid.getHoverName(), fluid.getAmount(), CAPACITY)
                .withStyle(ChatFormatting.GRAY));

        if (isPotionFluid(fluid)) {
            fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                    .addPotionTooltip(tooltip::add, 1.0F, 20.0F);
            tooltip.add(Component.translatable("item.synthesis.syringe.boost")
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
    }
}
