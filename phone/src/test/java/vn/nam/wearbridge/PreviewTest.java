package vn.nam.wearbridge;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class PreviewTest {
    @Test public void samplesNearDoubleThePreviewEdgeWithoutLosingPreviewResolution() {
        int edge = Packet.MAX_PREVIEW_EDGE;
        assertEquals(1, Preview.sampleSize(edge));
        assertEquals(1, Preview.sampleSize(2 * edge - 1));
        assertEquals(2, Preview.sampleSize(2 * edge));
        assertEquals(2, Preview.sampleSize(4 * edge - 1));
        assertEquals(4, Preview.sampleSize(4 * edge));
    }

    @Test public void decodedEdgeRemainsBoundedForLargeSourcePhotos() {
        int edge = 32_768;
        int sample = Preview.sampleSize(edge);
        assertTrue(edge / sample >= Packet.MAX_PREVIEW_EDGE);
        assertTrue(edge / sample < 2 * Packet.MAX_PREVIEW_EDGE);
    }
}
