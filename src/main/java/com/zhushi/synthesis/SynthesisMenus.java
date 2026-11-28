package com.zhushi.synthesis;

import com.zhushi.synthesis.content.detection.AcademicJournalMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 非方块 GUI 的 MenuType 注册（学术期刊等物品类 GUI 用）。
 *
 * <p>用 {@link IMenuTypeExtension#create} 而不是 {@code new MenuType<>(...)}+{@code FeatureFlags}：
 * NeoForge 的工厂会读服务端在打开界面时附加的 {@code RegistryFriendlyByteBuf}，
 * 与 {@code MenuScreens.register} 的客户端构造方式配套。
 */
public final class SynthesisMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, SynthesisMod.MOD_ID);

    /** 学术期刊 GUI（物品右键打开，非方块）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<AcademicJournalMenu>> ACADEMIC_JOURNAL =
            MENUS.register("academic_journal", () -> IMenuTypeExtension.create(AcademicJournalMenu::new));

    private SynthesisMenus() {
    }
}
