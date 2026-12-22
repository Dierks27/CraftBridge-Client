package com.dierks.craftbridge.client.fabric;

import mezz.jei.fabric.events.JeiLifecycleEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The gate between the server's recipe updates and JEI's restart, run against the pinned Fabric
 * API's events and the pinned JEI's own event. Nobody can start a client in CI, so this is where
 * a JEI or Fabric API update that moves what the gate leans on would show.
 *
 * <p>A counting listener stands in for JEI's: in the game the one listener on that event is
 * JEI's stop and start.
 */
class JeiRecipeUpdateGateTest {

    /** An event built the way JEI builds its own (JeiLifecycleEvents.createRunnableEvent). */
    private static Event<Runnable> runnableEvent() {
        return EventFactory.createArrayBacked(Runnable.class, callbacks -> () -> {
            for (Runnable callback : callbacks) {
                callback.run();
            }
        });
    }

    /** What JEI's mixin does for every ClientboundUpdateRecipesPacket. */
    private static void serverSendsARecipeUpdate(Event<Runnable> event) {
        event.invoker().run();
    }

    @Test
    void withoutTheGateEveryRecipeUpdateRestartsJei() {
        Event<Runnable> event = runnableEvent();
        int[] restarts = {0};
        event.register(() -> restarts[0]++);
        for (int i = 0; i < 200; i++) {
            serverSendsARecipeUpdate(event);
        }
        assertEquals(200, restarts[0], "the storm 0.5.1 let through: one JEI restart per update");
    }

    @Test
    void aStormOfTwoHundredHeldUpdatesReachesJeiNotOnceAndIsAnsweredOnce() {
        Event<Runnable> event = runnableEvent();
        int[] restarts = {0};
        int[] asked = {0};
        event.register(() -> restarts[0]++);
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> {
            asked[0]++;
            return true;
        }, event);
        assertTrue(gate.check());

        for (int i = 0; i < 200; i++) {
            serverSendsARecipeUpdate(event);
        }
        assertEquals(200, asked[0]);
        assertEquals(0, restarts[0], "JEI's handler did not run inside the packet handler, not even once");

        assertTrue(gate.runJeisRecipeUpdate(), "the one answer, later, from the client tick");
        assertEquals(1, restarts[0]);
    }

    @Test
    void whenNothingIsHeldEveryUpdateGoesStraightToJei() {
        Event<Runnable> event = runnableEvent();
        int[] restarts = {0};
        event.register(() -> restarts[0]++);
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> false, event);
        assertTrue(gate.check());
        for (int i = 0; i < 5; i++) {
            serverSendsARecipeUpdate(event);
        }
        assertEquals(5, restarts[0], "joining, and every server without CraftBridge: exactly as without the mod");
    }

    @Test
    void aLaterListenerDropsTheGateAndTheNextCheckPutsItBack() {
        Event<Runnable> event = runnableEvent();
        int[] restarts = {0};
        int[] other = {0};
        event.register(() -> restarts[0]++);
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> true, event);
        assertTrue(gate.check());
        Runnable installed = event.invoker();
        assertTrue(gate.check(), "checking again changes nothing");
        assertSame(installed, event.invoker());

        event.register(() -> other[0]++); // Fabric API rebuilds the invoker from its listeners
        serverSendsARecipeUpdate(event);
        assertEquals(1, restarts[0], "until the next tick's check the update is JEI's again");

        assertTrue(gate.check());
        assertSame(installed, event.invoker());
        for (int i = 0; i < 200; i++) {
            serverSendsARecipeUpdate(event);
        }
        assertEquals(1, restarts[0]);
        assertTrue(gate.runJeisRecipeUpdate());
        assertEquals(2, restarts[0]);
        assertEquals(2, other[0], "and the later listener is part of what runs, as Fabric API would have run it");
    }

    @Test
    void aGateThatFailsLeavesTheEventAsItFoundItAndStaysOut() {
        Event<Runnable> event = runnableEvent();
        int[] restarts = {0};
        event.register(() -> restarts[0]++);
        Runnable jeis = event.invoker();
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> {
            throw new IllegalStateException("the shared code broke");
        }, event);
        assertTrue(gate.check());

        serverSendsARecipeUpdate(event);
        assertEquals(1, restarts[0], "the update is not lost: JEI's handler ran");
        assertSame(jeis, event.invoker(), "JEI's own invoker is back");
        assertFalse(gate.check(), "and the gate does not try again");
        assertFalse(gate.runJeisRecipeUpdate());
        serverSendsARecipeUpdate(event);
        assertEquals(2, restarts[0]);
    }

    @Test
    void nothingIsConcludedAboutRecipesTheGateDoesNotKnow() {
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> true, runnableEvent());
        assertEquals(OptionalInt.empty(), gate.contentOf(new Object()),
                "only Fabric API's own synced recipes are compared; anything else counts as new");
    }

    @Test
    void theGateFindsAndTakesThePinnedJeisOwnEvent() {
        // The real event of the pinned JEI, found by name as in the game. Its listeners cannot
        // be taken off again, so everything about it is in this one test.
        Event<Runnable> jeis = JeiLifecycleEvents.AFTER_RECIPES_UPDATED;
        int[] restarts = {0};
        boolean[] hold = {true};
        jeis.register(() -> restarts[0]++);
        JeiRecipeUpdateGate gate = new JeiRecipeUpdateGate(() -> hold[0], null);
        assertTrue(gate.check(), "JEI's event class, its field, or Fabric API's invoker field has moved");

        for (int i = 0; i < 200; i++) {
            serverSendsARecipeUpdate(jeis);
        }
        assertEquals(0, restarts[0]);
        assertTrue(gate.runJeisRecipeUpdate());
        assertEquals(1, restarts[0]);

        hold[0] = false;
        serverSendsARecipeUpdate(jeis);
        assertEquals(2, restarts[0]);
    }
}
