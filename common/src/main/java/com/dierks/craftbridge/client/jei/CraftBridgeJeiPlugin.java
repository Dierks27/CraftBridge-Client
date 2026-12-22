package com.dierks.craftbridge.client.jei;

import com.dierks.craftbridge.client.CatalogCache;
import com.dierks.craftbridge.client.RecipeResults;
import com.dierks.craftbridge.link.ItemIdentity;
import com.mojang.logging.LogUtils;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.transfer.IRecipeTransferInfo;
import mezz.jei.api.registration.IExtraIngredientRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/** Where the mod meets JEI. Everything else it does is networking. */
@JeiPlugin
public class CraftBridgeJeiPlugin implements IModPlugin {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Identifier UID =
            Identifier.fromNamespaceAndPath("craftbridge_client", "craftbridge");

    /** JEI's own crafting-table handler, reproduced exactly: grid slots 1 to 9, inventory 10 to 45. */
    private static final int RECIPE_SLOT_START = 1;
    private static final int RECIPE_SLOT_COUNT = 9;
    private static final int INVENTORY_SLOT_START = 10;
    private static final int INVENTORY_SLOT_COUNT = 36;

    /**
     * Says so in the log, because the alternative is silence. On Fabric this class is only
     * ever constructed if fabric.mod.json declares the {@code jei_mod_plugin} entrypoint —
     * the {@code @JeiPlugin} annotation has CLASS retention and is what NeoForge scans, not
     * something Fabric can see. Without that entrypoint nothing below runs and the [+] quietly
     * falls back to JEI's own handler, which is exactly what happened in 0.2.1.
     */
    public CraftBridgeJeiPlugin() {
        LOGGER.info("CraftBridge: JEI plugin loaded");
    }

    @Override
    public Identifier getPluginUid() {
        return UID;
    }

    /**
     * Give the server's custom items their own tiles in the item list. A renamed vanilla item
     * carrying plugin data is not a registry entry of its own, so without this JEI has nothing
     * to show and nothing to look a recipe up from, which is why those recipes looked missing.
     */
    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        Custom custom = customItems();
        thisStart = custom;
        // The rules go in with the items: every key JEI asks for from here on, for a tile, a
        // recipe slot or a stack in the hand, is worked out under the catalog JEI was given.
        CustomItems.registered(custom.stacks().subList(0, custom.listed()),
                custom.stacks().subList(custom.listed(), custom.stacks().size()), custom.rules());
        Set<Item> seen = new HashSet<>();
        StringJoiner layered = new StringJoiner(", ");
        for (ItemStack stack : custom.stacks()) {
            if (!seen.add(stack.getItem())) {
                continue;
            }
            // An item JEI's own plugin already tells apart (a potion: the server's drinks are
            // built on one) keeps that rule for every stack that is not a custom item.
            if (SubtypeLayers.claim(registration, stack.getItem()) == SubtypeLayers.Claim.LAYERED) {
                layered.add(String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));
            } else {
                registration.registerSubtypeInterpreter(stack.getItem(), CatalogSubtypes.INSTANCE);
            }
        }
        StringJoiner bases = new StringJoiner(", ");
        seen.forEach(item -> bases.add(String.valueOf(BuiltInRegistries.ITEM.getKey(item))));
        LOGGER.info("CraftBridge: registered subtypes for {} custom item base(s) [{}]{}", seen.size(), bases,
                layered.length() == 0 ? "" : "; over JEI's own rule for [" + layered + "]");
    }

    @Override
    public void registerExtraIngredients(IExtraIngredientRegistration registration) {
        // The same items the subtypes were just registered for: read once per start, not twice.
        Custom custom = thisStart != null ? thisStart : customItems();
        thisStart = null;
        if (!custom.stacks().isEmpty()) {
            registration.addExtraItemStacks(custom.stacks());
        }
    }

    /**
     * The server's recipes with their real ingredients, in JEI's own categories. The copies of
     * the same recipes that came through Fabric's recipe sync are hidden once JEI is up
     * ({@link #onRuntimeAvailable}).
     */
    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        try {
            ExactRecipeDisplays.register(registration);
        } catch (RuntimeException e) {
            // JEI must come up whatever a stored file holds: it then shows what it always did.
            LOGGER.warn("CraftBridge: could not give JEI the server's exact recipes: {}", e.toString());
        }
    }

    /** One of each custom item, the first {@code listed} of them the catalog's, and the rules that tell them apart. */
    private record Custom(List<ItemStack> stacks, int listed, ItemIdentity.Rules rules) {
    }

    /** What {@link #registerItemSubtypes} read for the JEI start in progress, until it is used. */
    private Custom thisStart;

    /**
     * The server's custom items, one of each: the stored catalog, plus the results of the
     * CraftBridge recipes the server has synced (Fabric only, and only on a CraftBridge server),
     * which are current even when the stored catalog is a session behind. The catalog comes
     * first, so where both know an item the tile shows the look the server sent for this player.
     */
    private static Custom customItems() {
        CatalogCache.Catalog catalog = CatalogCache.read();
        Map<CustomItems.Key, ItemStack> unique = new LinkedHashMap<>();
        for (ItemStack stack : catalog.stacks()) {
            unique.putIfAbsent(CustomItems.keyOf(stack, catalog.rules()), stack);
        }
        int fromCatalog = unique.size();
        for (ItemStack stack : RecipeResults.dressedUp()) {
            unique.putIfAbsent(CustomItems.keyOf(stack, catalog.rules()), stack);
        }
        if (unique.size() > fromCatalog) {
            LOGGER.info("CraftBridge: {} custom item(s) from the server's synced recipes that the stored"
                    + " catalog does not list yet", unique.size() - fromCatalog);
        }
        return new Custom(List.copyOf(unique.values()), fromCatalog, catalog.rules());
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiScreens.runtimeAvailable(jeiRuntime);
        ExactRecipeDisplays.hideSyncedTwins(jeiRuntime.getRecipeManager());
        // Said a moment later, from the client tick, and once for however many starts in a row.
        JeiSelfCheck.owe(jeiRuntime, ExactRecipeDisplays.registeredRecipes());
        JeiRestart.jeiStarted();
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiScreens.runtimeUnavailable();
        JeiSelfCheck.cancel();
        JeiRestart.jeiStopped();
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        IRecipeTransferHandlerHelper helper = registration.getTransferHelper();
        // JEI keeps one handler per (menu, recipe type), so registering ours replaces the stock
        // one. Keep a stock one to hand back to whenever there is no CraftBridge session.
        IRecipeTransferInfo<CraftingMenu, RecipeHolder<CraftingRecipe>> stock =
                helper.createBasicRecipeTransferInfo(CraftingMenu.class, MenuType.CRAFTING, RecipeTypes.CRAFTING,
                        RECIPE_SLOT_START, RECIPE_SLOT_COUNT, INVENTORY_SLOT_START, INVENTORY_SLOT_COUNT);
        registration.addRecipeTransferHandler(
                new StorageTransferHandler(helper, helper.createUnregisteredRecipeTransferHandler(stock)),
                RecipeTypes.CRAFTING);
        LOGGER.info("CraftBridge: [+] handler registered for the crafting menu");
    }
}
