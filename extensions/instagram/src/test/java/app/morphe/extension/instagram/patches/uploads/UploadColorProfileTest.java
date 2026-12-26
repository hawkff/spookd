package app.morphe.extension.instagram.patches.uploads;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.IOException;
import java.nio.ByteBuffer;

public class UploadColorProfileTest {
    // One description, a device model and an XYZ table with unreferenced padding.
    static byte[] profile(boolean clean) {
        ByteBuffer data = ByteBuffer.allocate(256);
        data.putInt(256).putInt(clean ? 0 : 42).putInt(0x04000000);
        data.position(24);
        data.putShort((short) (clean ? 2000 : 2026)).putShort((short) 1).putShort((short) 1);
        data.position(36);
        data.put("acsp".getBytes(US_ASCII));
        if (!clean) {
            data.position(48);
            data.put("DeviceID".getBytes(US_ASCII));
            data.position(80);
            data.put("User".getBytes(US_ASCII));
        }
        data.position(128);
        data.putInt(clean ? 2 : 3);
        data.put("desc".getBytes(US_ASCII)).putInt(168).putInt(40);
        if (!clean) data.put("dmdd".getBytes(US_ASCII)).putInt(208).putInt(16);
        data.put("rXYZ".getBytes(US_ASCII)).putInt(224).putInt(20);
        data.position(168);
        data.put("mluc".getBytes(US_ASCII)).putInt(0).putInt(1).putInt(12);
        data.put("enUS".getBytes(US_ASCII)).putInt(clean ? 0 : 10).putInt(28);
        if (!clean) {
            data.put("Owner".getBytes(java.nio.charset.StandardCharsets.UTF_16BE));
            data.position(208);
            data.put("text".getBytes(US_ASCII)).putInt(0).put("Camera".getBytes(US_ASCII));
            data.position(244);
            data.put("Private".getBytes(US_ASCII));
        }
        data.position(224);
        data.put("XYZ ".getBytes(US_ASCII)).putInt(0).putInt(10).putInt(20).putInt(30);
        return data.array();
    }

    @Test
    public void redactsHeaderAndLabelsWithoutChangingTheTransform() throws IOException {
        assertArrayEquals(profile(true), UploadColorProfile.clean(profile(false)));
        assertArrayEquals(profile(true), UploadColorProfile.clean(profile(true)));
    }

    @Test
    public void refusesUnknownOrOverlappingTables() {
        byte[] overlap = ByteBuffer.wrap(profile(false)).putInt(148, 180).array();
        assertThrows(IOException.class, () -> UploadColorProfile.clean(overlap));
        byte[] unknown = ByteBuffer.wrap(profile(false)).putInt(224, 0).array();
        assertThrows(IOException.class, () -> UploadColorProfile.clean(unknown));
        assertThrows(IOException.class, () -> UploadColorProfile.clean(new byte[24]));
    }
}
