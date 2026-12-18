package top.ihomy.app.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 不访问 Android 存储，复现冷启动、跨进程重启和回退。 */
public class WebLaunchTest {
    @Test
    public void stageOnlyAffectsNextLaunchAndRequiresMatchingAck() {
        WebLaunch.State state = new WebLaunch.State();
        state.active = "V18.3";
        state.pending = "V18.4";
        assertEquals("V18.3", state.active);
        assertFalse(state.accepts("V18.3"));
        assertFalse(state.accepts("V18.4"));
        state.begin();
        assertEquals("V18.4", state.active);
        assertEquals("V18.3", state.previous);
        assertEquals("", state.pending);
        assertTrue(state.trial);
        assertFalse(state.acknowledge("V18.3"));
        assertFalse(state.accepts("V18.5"));
        assertTrue(state.acknowledge("V18.4"));
        state.begin();
        assertEquals("V18.4", state.active);
        assertFalse(state.trial);
        assertTrue(state.accepts("V18.5"));
    }

    @Test
    public void processDiedBeforeReadyRestoresPreviousAndBlocksBadVersion() {
        WebLaunch.State state = new WebLaunch.State();
        state.active = "V18.3";
        state.pending = "V18.4";
        state.begin();
        state.begin();
        assertEquals("V18.3", state.active);
        assertEquals("V18.4", state.failed);
        assertFalse(state.trial);
        assertFalse(state.accepts("V18.4"));
        assertTrue(state.accepts("V18.5"));
    }

    @Test
    public void timeoutFallsBackAllTheWayToBundledResources() {
        WebLaunch.State state = new WebLaunch.State();
        state.active = "V18.3";
        state.pending = "V18.4";
        state.begin();
        state.rollback();
        assertEquals("V18.3", state.active);
        state.rollback();
        assertEquals("", state.active);
        assertEquals("V18.4", state.failed);
        assertFalse(state.accepts("V18.3"));
        assertFalse(state.accepts("V18.4"));
        assertTrue(state.accepts("V18.5"));
    }
}
