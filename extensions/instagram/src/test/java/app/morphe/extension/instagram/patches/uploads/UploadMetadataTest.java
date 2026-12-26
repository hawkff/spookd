package app.morphe.extension.instagram.patches.uploads;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import javax.imageio.ImageIO;

public class UploadMetadataTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void retriesReuseOnlyIdenticalOutputAndCleanupLeavesTheOriginal() throws Exception {
        File source = temp.newFile("original");
        File cache = temp.newFolder();
        ImageIO.write(new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB), "jpg", source);
        byte[] bytes = Files.readAllBytes(source.toPath());
        File first = UploadMetadata.stage(source, cache);
        assertTrue(first.getName().endsWith(".jpg"));
        assertArrayEquals(bytes, Files.readAllBytes(first.toPath()));
        assertEquals(first, UploadMetadata.stage(source, cache));
        assertEquals(1, first.getParentFile().list().length);

        assertTrue(first.setLastModified(1));
        UploadMetadata.cleanup(cache);
        assertEquals(0, first.getParentFile().list().length);
        assertArrayEquals(bytes, Files.readAllBytes(source.toPath()));
    }

    @Test
    public void failureNeverPublishesTheOriginalOrAPartialCopy() throws Exception {
        File source = temp.newFile();
        File cache = temp.newFolder();
        byte[] truncated = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe1, 0, 12};
        Files.write(source.toPath(), truncated);
        assertThrows(IOException.class, () -> UploadMetadata.stage(source, cache));
        assertEquals(0, cache.listFiles()[0].list().length);
        assertArrayEquals(truncated, Files.readAllBytes(source.toPath()));
    }
}
