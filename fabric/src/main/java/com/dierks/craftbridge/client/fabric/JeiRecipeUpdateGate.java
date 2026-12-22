package com.dierks.craftbridge.client.fabric;

import com.dierks.craftbridge.client.ClientRegistries;
import com.dierks.craftbridge.client.SyncedRecipes;
import com.dierks.craftbridge.client.jei.JeiRestart;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.recipe.v1.sync.ClientRecipeSynchronizedEvent;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.recipe.v1.FabricRecipeAccess;
import net.fabricmc.fabric.api.recipe.v1.sync.SynchronizedRecipes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.OptionalInt;
import java.util.function.BooleanSupplier;

/**
 * Stands between the server's recipe updates and JEI's answer to them.
 *
 * <p>JEI on Fabric answers every {@code ClientboundUpdateRecipesPacket} by stopping and starting
 * itself, there and then, inside the packet handler: its mixin on the handler calls the invoker
 * of its own event, {@code JeiLifecycleEvents.AFTER_RECIPES_UPDATED}, and the one listener on
 * that event is the stop and start. A Paper server sends that packet to everyone each time any
 * plugin adds or removes one recipe, so a plugin reload was a couple of hundred JEI restarts in
 * a row and a window that did not answer for most of a minute.
 *
 * <p>JEI's API offers no say in this, so the gate takes the place of that event's invoker. It
 * asks {@link JeiRestart#holdRecipeUpdate} whether to hold the update; when not (JEI is not up
 * yet, or this is the first update of a burst on a server without CraftBridge) it runs the
 * invoker it replaced, at once, exactly as before. Held updates are answered later from the
 * client tick, once for all of them: on a CraftBridge server only if there is something new for
 * JEI to read, on any other server with one run of the invoker it replaced.
 *
 * <p>This leans on two things that are not API: JEI's event class, found by name, and the field
 * Fabric API's {@code Event} keeps its invoker in. If either is not where it was, the gate is
 * not installed, the log says so once, and JEI behaves exactly as it does without it. A test
 * runs the swap against the pinned JEI and Fabric API, so an update that moves either fails the
 * build rather than a player's game.
 *
 * <p>Registering another listener on the event makes Fabric API rebuild the invoker, which
 * drops the gate; {@link #check} is called every client tick and puts it back.
 */
final class JeiRecipeUpdateGate implements JeiRestart.Loader {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String JEI_EVENTS = "mezz.jei.fabric.events.JeiLifecycleEvents";
    private static final String JEI_EVENT = "AFTER_RECIPES_UPDATED";

    private final BooleanSupplier hold;
    /** What the event's invoker is swapped for; one instance, so the gate can tell its own. */
    private final Runnable gate = this::recipesUpdated;

    private Event<Runnable> event;
    private Field invoker;
    /** The invoker the gate stands in front of: JEI's own answer to a recipe update. */
    private volatile Runnable jeisAnswer;
    private boolean gaveUp;

    JeiRecipeUpdateGate() {
        this(JeiRestart::holdRecipeUpdate, null);
    }

    /**
     * For the tests: the decision to hold comes from the caller, not from the running game.
     *
     * @param event the event to stand in front of, or null for JEI's own, found by name
     */
    JeiRecipeUpdateGate(BooleanSupplier hold, Event<Runnable> event) {
        this.hold = hold;
        this.event = event;
    }

    /**
     * Install the gate, or put it back if something rebuilt the event's invoker. Cheap enough to
     * call every tick: one field read when there is nothing to do.
     *
     * @return whether the gate is in place
     */
    boolean check() {
        if (gaveUp) {
            return false;
        }
        try {
            if (invoker == null) {
                find();
            }
            Runnable current = event.invoker();
            if (current == gate) {
                return true;
            }
            if (current == null) {
                throw new IllegalStateException("the event has no invoker");
            }
            boolean first = jeisAnswer == null;
            jeisAnswer = current;
            invoker.set(event, gate);
            if (event.invoker() != gate) {
                throw new IllegalStateException("the event did not take the gate");
            }
            if (first) {
                LOGGER.info("CraftBridge: JEI now answers a burst of recipe updates from the server once, not once each");
            } else {
                LOGGER.debug("CraftBridge: JEI's recipe-update event was rebuilt; gate put back");
            }
            return true;
        } catch (Throwable e) {
            giveUp(e);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private void find() throws ReflectiveOperationException {
        if (event == null) {
            Class<?> events = Class.forName(JEI_EVENTS, true, JeiRecipeUpdateGate.class.getClassLoader());
            Object found = events.getField(JEI_EVENT).get(null);
            if (!(found instanceof Event<?> jeis) || !(jeis.invoker() instanceof Runnable)) {
                throw new IllegalStateException(JEI_EVENT + " is not an event of Runnable");
            }
            event = (Event<Runnable>) jeis;
        }
        Field field = Event.class.getDeclaredField("invoker");
        field.setAccessible(true);
        invoker = field;
    }

    /** Leave JEI exactly as it was found, and say so once. */
    private void giveUp(Throwable why) {
        gaveUp = true;
        Runnable original = jeisAnswer;
        try {
            if (event != null && invoker != null && original != null && event.invoker() == gate) {
                invoker.set(event, original);
            }
        } catch (Throwable ignored) {
            // The gate stays in then, and passes every update straight through: see below.
        }
        LOGGER.warn("CraftBridge: could not get between the server's recipe updates and JEI ({}); JEI restarts on"
                + " every one of them, as it does without this mod", why.toString());
    }

    /** What JEI's mixin calls for every recipe update the server sends. */
    private void recipesUpdated() {
        Runnable jei = jeisAnswer;
        if (jei == null) {
            return;
        }
        boolean held = false;
        if (!gaveUp) {
            try {
                held = hold.getAsBoolean();
            } catch (Throwable e) {
                giveUp(e);
            }
        }
        if (!held) {
            jei.run(); // exactly what would have happened without the gate
        }
    }

    // ---- JeiRestart.Loader -----------------------------------------------------------

    @Override
    public boolean runJeisRecipeUpdate() {
        Runnable jei = jeisAnswer;
        if (jei == null || gaveUp) {
            return false;
        }
        jei.run();
        return true;
    }

    /**
     * The same object for as long as Fabric API holds the same recipes: the caller tells by that
     * whether it has handed these back before.
     */
    @Override
    public Object heldSyncedRecipes() {
        return synced();
    }

    @Override
    public void announceSyncedRecipes() {
        SynchronizedRecipes held = synced();
        if (held == null) {
            return;
        }
        // Fabric API's own event, with the recipes Fabric API still holds: JEI's listener takes
        // them exactly as it did when the server sent them.
        ClientRecipeSynchronizedEvent.EVENT.invoker().onRecipesSynchronized(Minecraft.getInstance(), held);
    }

    @Override
    public OptionalInt contentOf(Object heldSyncedRecipes) {
        if (!(heldSyncedRecipes instanceof SynchronizedRecipes held)) {
            return OptionalInt.empty();
        }
        return SyncedRecipes.contentFingerprint(held.recipes(), ClientRegistries.current());
    }

    /** The synced recipes the current connection's recipe container holds, or null for none. */
    private static SynchronizedRecipes synced() {
        Minecraft client = Minecraft.getInstance();
        ClientPacketListener connection = client.getConnection();
        if (connection == null || client.level == null) {
            return null;
        }
        Object recipes = connection.recipes();
        if (recipes instanceof FabricRecipeAccess access) {
            SynchronizedRecipes held = access.getSynchronizedRecipes();
            return held == null || held.recipes().isEmpty() ? null : held;
        }
        return null;
    }
}
