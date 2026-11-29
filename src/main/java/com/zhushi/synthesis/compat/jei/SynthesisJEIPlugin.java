package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.AllBlocks;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.SynthesisMod;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import com.mojang.logging.LogUtils;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;


@JeiPlugin
public class SynthesisJEIPlugin implements IModPlugin {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var jeiHelpers = registration.getJeiHelpers();
        var guiHelper = jeiHelpers.getGuiHelper();

        registration.addRecipeCategories(
                new DistillationRecipeCategory(guiHelper),
                new LiquefactionRecipeCategory(guiHelper),
                new LiquefactionFractionRecipeCategory(guiHelper),
                new ReactorRecipeCategory(guiHelper),
                new ElectrolysisRecipeCategory(guiHelper),
                new BleachingRecipeCategory(guiHelper)
        );
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // 配方由数据包 JSON 驱动（/reload 后 JEI 随 RecipeManager 重建自动刷新）。
        // 注意：JEI 可能在 level 尚未赋值时调用本方法，因此这里同时尝试连接上的 RecipeManager，
        // 避免整类配方（例如氨气合成）在 JEI 中静默缺失。
        RecipeManager recipeManager = resolveRecipeManager();
        if (recipeManager == null) {
            LOGGER.warn("JEI 配方注册时拿不到 RecipeManager，本次跳过（进入世界后 /reload 可恢复）");
            return;
        }

        registration.addRecipes(
                SynthesisRecipeTypes.DISTILLATION,
                recipeManager.getAllRecipesFor(SynthesisRecipes.DISTILLATION_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        registration.addRecipes(
                SynthesisRecipeTypes.LIQUEFACTION,
                recipeManager.getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        registration.addRecipes(
                SynthesisRecipeTypes.LIQUEFACTION_FRACTION,
                recipeManager.getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_FRACTION_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        registration.addRecipes(
                SynthesisRecipeTypes.REACTOR,
                recipeManager.getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        registration.addRecipes(
                SynthesisRecipeTypes.ELECTROLYSIS,
                recipeManager.getAllRecipesFor(SynthesisRecipes.ELECTROLYSIS_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        registration.addRecipes(
                SynthesisRecipeTypes.BLEACHING,
                recipeManager.getAllRecipesFor(SynthesisRecipes.BLEACHING_TYPE.get())
                        .stream().map(RecipeHolder::value).toList()
        );

        // 需求 #11：研究笔记没有「合成配方」，JEI 里查这张纸会一片空白。
        // 先给一条通用说明（来源 = 哪台仪器、样品怎么来、为什么每张笔记只对应一种物质）；
        // 以后要做「每物质一条」再按物质数据逐条注册。
        registration.addIngredientInfo(
                new ItemStack(SynthesisItems.MASS_SPEC_NOTE.get()),
                VanillaTypes.ITEM_STACK,
                Component.translatable("jei.synthesis.info.mass_spec_note")
        );
        registration.addIngredientInfo(
                new ItemStack(SynthesisItems.NMR_NOTE.get()),
                VanillaTypes.ITEM_STACK,
                Component.translatable("jei.synthesis.info.nmr_note")
        );
        registration.addIngredientInfo(
                new ItemStack(SynthesisItems.ACADEMIC_JOURNAL.get()),
                VanillaTypes.ITEM_STACK,
                Component.translatable("jei.synthesis.info.academic_journal")
        );
    }

    /** 依次尝试客户端世界与连接上的配方管理器 */
    @Nullable
    private static RecipeManager resolveRecipeManager() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) return minecraft.level.getRecipeManager();
        if (minecraft.getConnection() != null) return minecraft.getConnection().getRecipeManager();
        return null;
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisItems.DISTILLATION_CONTROLLER.get()),
                SynthesisRecipeTypes.DISTILLATION
        );
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()),
                SynthesisRecipeTypes.LIQUEFACTION
        );
        // 分层分离：同一台液化器控制器（多层储罐塔）的第二种用法
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()),
                SynthesisRecipeTypes.LIQUEFACTION_FRACTION
        );
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisBlocks.REACTOR.get()),
                SynthesisRecipeTypes.REACTOR
        );
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisBlocks.ELECTROLYZER.get()),
                SynthesisRecipeTypes.ELECTROLYSIS
        );
        registration.addRecipeCatalyst(
                new ItemStack(SynthesisBlocks.ELECTROLYSIS_CELL.get()),
                SynthesisRecipeTypes.ELECTROLYSIS
        );
        // 风扇漂白：催化剂是 Create 的鼓风机（气流穿过漂白液时激活）
        registration.addRecipeCatalyst(
                new ItemStack(AllBlocks.ENCASED_FAN.get()),
                SynthesisRecipeTypes.BLEACHING
        );
    }
}
