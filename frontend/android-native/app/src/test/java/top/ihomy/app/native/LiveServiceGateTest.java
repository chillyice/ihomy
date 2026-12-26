package top.ihomy.app.nativeclient.platform.live;

import org.junit.Test;
import static org.junit.Assert.*;

public class LiveServiceGateTest {
    @Test public void resumeAndDeepLinksDoNotReissueForegroundCommands() {
        LiveServiceGate gate = new LiveServiceGate();
        assertTrue(gate.request(5));
        assertFalse(gate.running());
        for (int i = 0; i < 50; i++) assertFalse(gate.request(10 + i));
        gate.started();
        assertTrue(gate.running());
        for (int i = 0; i < 165; i++) assertFalse(gate.request(60_000L * (i + 1)));
        gate.destroyed();
        assertTrue(gate.request(12_000_000L));
    }

    @Test public void failedOrLostRequestCanBeRetried() {
        LiveServiceGate gate = new LiveServiceGate();
        assertTrue(gate.request(1));
        gate.failed();
        assertTrue(gate.request(2));
        assertFalse(gate.request(30_001));
        assertTrue(gate.request(30_002));
    }

    @Test public void logoutBeforeDeliveryAndRapidReenableKeepTheLastDecision() {
        LiveServiceGate gate = new LiveServiceGate();
        assertTrue(gate.request(1));
        gate.stop();
        gate.started();
        assertTrue(gate.stopped());
        assertFalse(gate.running());
        assertTrue(gate.request(2));
        gate.destroyed();
        assertFalse(gate.request(3));
        gate.started();
        assertTrue(gate.running());
        gate.stop();
        assertFalse(gate.running());
    }

    @Test public void stickyRestartDoesNotNeedAnActivity() {
        LiveServiceGate gate = new LiveServiceGate();
        assertFalse(gate.stopped());
        gate.started();
        assertFalse(gate.request(1));
    }
}
