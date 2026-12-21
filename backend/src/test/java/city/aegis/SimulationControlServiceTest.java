package city.aegis;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SimulationControlServiceTest {
    @Test
    void manualZeroIsPreservedByFeedback() {
        var controls = new SimulationControlService();
        controls.update("SL", "manual", 0);
        controls.adjust("SL", 100);
        assertEquals(0, controls.all().get("SL").percent());
        assertEquals("manual", controls.all().get("SL").mode());
    }

    @Test
    void adaptiveChangesAreBounded() {
        var controls = new SimulationControlService();
        controls.update("WS", "ai", 80);
        controls.adjust("WS", 200);
        assertEquals(77, controls.all().get("WS").percent());
        controls.update("WS", "ai", 100);
        controls.adjust("WS", -100);
        assertEquals(100, controls.all().get("WS").percent());
    }

    @Test
    void rejectsInvalidTargets() {
        var controls = new SimulationControlService();
        assertThrows(IllegalArgumentException.class, () -> controls.update("XX", "manual", 50));
        assertThrows(IllegalArgumentException.class, () -> controls.update("SL", "manual", Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> controls.update("SL", "manual", 101));
    }
}
