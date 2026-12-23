package vn.nam.wearbridge;

import org.junit.Test;
import vn.nam.wearbridge.PhoneStatus.Fix;
import vn.nam.wearbridge.PhoneStatus.Watch;
import static org.junit.Assert.*;

public final class PhoneStatusTest {
    @Test public void worksOnlyWhenEverythingIsConfirmed() {
        for (int flags = 0; flags < 16; flags++) {
            boolean access = (flags & 1) != 0, listening = (flags & 2) != 0, paused = (flags & 4) != 0, source = (flags & 8) != 0;
            for (Watch watch : Watch.values()) {
                boolean good = access && listening && !paused && source && watch == Watch.NEARBY;
                PhoneStatus status = PhoneStatus.of(access, listening, paused, source, watch);
                assertEquals(status.toString(), good, status.working());
                assertEquals(status.toString(), good, status.headline().equals("Đang hoạt động"));
            }
        }
    }

    @Test public void theFirstObstacleGetsTheOneAction() {
        assertEquals(Fix.ALLOW_READING, PhoneStatus.of(false, false, true, false, Watch.NONE).fix());
        assertEquals(Fix.RESUME, PhoneStatus.of(true, true, true, false, Watch.NONE).fix());
        assertEquals("Chưa chọn ứng dụng", PhoneStatus.of(true, true, false, false, Watch.NONE).headline());
        assertEquals(Fix.CHOOSE_APPS, PhoneStatus.of(true, true, false, false, Watch.NONE).fix());
        assertEquals(Fix.OPEN_ACCESS, PhoneStatus.of(true, false, false, true, Watch.NEARBY).fix());
        for (Watch watch : new Watch[]{Watch.NONE, Watch.SEVERAL, Watch.UNKNOWN}) {
            PhoneStatus status = PhoneStatus.of(true, true, false, true, watch);
            assertEquals(Fix.CHECK_WATCH, status.fix());
            assertFalse(status.detail().isEmpty());
        }
    }

    @Test public void anUnansweredCheckIsNotReportedAsAMissingWatch() {
        assertEquals("Đang kiểm tra đồng hồ…", PhoneStatus.of(true, true, false, true, Watch.CHECKING).headline());
        assertEquals("Chưa kiểm tra được đồng hồ", PhoneStatus.of(true, true, false, true, Watch.UNKNOWN).headline());
        assertEquals(Watch.NONE, Watch.nearby(0));
        assertEquals(Watch.NEARBY, Watch.nearby(1));
        assertEquals(Watch.SEVERAL, Watch.nearby(2));
    }

    @Test public void userTextHasNoDeveloperWords() {
        for (int flags = 0; flags < 16; flags++) for (Watch watch : Watch.values()) {
            PhoneStatus status = PhoneStatus.of((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, (flags & 8) != 0, watch);
            String text = (status.headline() + status.detail() + status.fix().label + watch.label).toLowerCase();
            for (String word : new String[]{"data layer", "remoteinput", "probe", "listener"}) assertFalse(text.contains(word));
        }
    }
}
