package app.morphe.extension.instagram.patches.uploads;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class UploadImageTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void jpegKeepsOnlyOrientationIccAndOriginalImageEvenWithCommentAfterScan() throws IOException {
        byte[] image = image("jpg");
        byte[] profile = UploadColorProfileTest.profile(false);
        byte[] first = segment(0xe2, bytes("ICC_PROFILE\0\1\2"), Arrays.copyOf(profile, 60));
        byte[] second = segment(0xe2, bytes("ICC_PROFILE\0\2\2"), Arrays.copyOfRange(profile, 60, profile.length));
        byte[] input = insert(image, 2, segment(0xe1, bytes("Exif\0\0"), tiff(6, true)),
                segment(0xe1, bytes("http://ns.adobe.com/xap/1.0/\0GPSLatitude")),
                segment(0xed, bytes("Photoshop 3.0\0IPTC")), first, second);
        input = insert(input, input.length - 2, segment(0xfe, bytes("private comment")));
        byte[] icc = segment(0xe2, bytes("ICC_PROFILE\0\1\1"), UploadColorProfileTest.profile(true));
        byte[] expected = insert(image, 2, segment(0xe1, bytes("Exif\0\0"), tiff(6, false)), icc);
        assertArrayEquals(expected, clean(input, "jpg"));
        assertArrayEquals(expected, clean(expected, "jpg"));
    }

    @Test
    public void stripsInlineJfifThumbnailButKeepsTheDensity() throws IOException {
        byte[] image = image("jpg");
        byte[] jfif = bytes("JFIF\0\1\2\1\0\110\0\110");
        byte[] original = segment(0xe0, jfif, bytes("\1\1rgb"));
        byte[] expected = segment(0xe0, jfif, bytes("\0\0"));
        assertArrayEquals(insert(image, 2, expected), clean(insert(image, 2, original), "jpg"));
        reject(insert(image, 2, segment(0xe0, jfif, bytes("\1\2rgb"))));
    }

    @Test
    public void progressiveJpegDropsCommentBetweenScansWithoutChangingStuffedBytes() throws IOException {
        byte[] image = jpeg(true);
        int lastScan = new String(image, ISO_8859_1).lastIndexOf("\377\332");
        assertArrayEquals(image, clean(insert(image, lastScan, segment(0xfe, bytes("private"))), "jpg"));
    }

    @Test
    public void pngRewritesExifCrcAndDropsTextBeforeAndAfterIdat() throws IOException {
        byte[] image = image("png");
        byte[] gamma = chunk("gAMA", new byte[] {0, 0, (byte) 0xb1, (byte) 0x8f});
        byte[] input = insert(image, 33, gamma, chunk("eXIf", tiff(8, true)),
                chunk("tEXt", bytes("Author\0private")),
                chunk("iTXt", bytes("XML:com.adobe.xmp\0\0\0\0\0GPSLatitude")));
        input = insert(input, input.length - 12, chunk("tEXt", bytes("Comment\0private")));
        byte[] expected = insert(image, 33, gamma, chunk("eXIf", tiff(8, false)));
        assertArrayEquals(expected, clean(input, "png"));
        assertArrayEquals(expected, clean(expected, "png"));
        assertArrayEquals(image, clean(insert(image, 33, chunk("eXIf", tiff(1, true))), "png"));
    }

    @Test
    public void pngDropsThePrivateProfileNameButKeepsItsColorData() throws IOException {
        byte[] image = image("png");
        String profile = new String(UploadColorProfileTest.profile(false), ISO_8859_1);
        String scrubbed = new String(UploadColorProfileTest.profile(true), ISO_8859_1);
        byte[] named = chunk("iCCP", compressed("Camera owner\0\0", profile));
        byte[] clean = chunk("iCCP", compressed("ICC\0\0", scrubbed));
        assertArrayEquals(insert(image, 33, clean), clean(insert(image, 33, named), "png"));
    }

    @Test
    public void compressedPngTextIsRemovedUnlessItReferencesProvenance() throws IOException {
        byte[] image = image("png");
        byte[] text = chunk("zTXt", compressed("Comment\0\0", "private"));
        assertArrayEquals(image, clean(insert(image, 33, text), "png"));
        String large = "x".repeat(102400);
        byte[] comment = chunk("zTXt", compressed("Comment\0\0", large));
        assertArrayEquals(image, clean(insert(image, 33, comment), "png"));
        reject(insert(image, 33, chunk("zTXt", compressed("Comment\0\0", "x".repeat(1048577)))));
        byte[] signed = chunk("iTXt", compressed("XML:com.adobe.xmp\0\1\0\0\0", large + "dcterms:provenance"));
        reject(insert(image, 33, signed));
    }

    @Test
    public void rejectsMalformedOrMultiPictureJpegAndProvenance() throws IOException {
        byte[] image = image("jpg");
        reject(Arrays.copyOf(image, image.length - 1));
        reject(insert(image, image.length, image));
        reject(insert(image, 2, bytes("\377\341\0\1")));
        reject(insert(image, 2, segment(0xe1, bytes("Exif\0\0II"))));
        reject(insert(image, 2, segment(0xe1, bytes("Exif\0\0"), tiff(9, true))));
        reject(insert(image, 2, segment(0xe2, bytes("MPF\0"))));
        reject(insert(image, 2, segment(0xeb, bytes("JP\0\0jumb"))));
        reject(insert(image, 2, segment(0xe1, bytes("<dcterms:provenance>https://example.org"))));
    }

    @Test
    public void rejectsPngBadCrcMissingPixelsTrailingDataAnimationAndSignatures() throws IOException {
        byte[] image = image("png");
        reject(insert(Arrays.copyOf(image, 33), 33, chunk("IEND", new byte[0])));
        reject(insert(image, image.length, new byte[1]));
        reject(insert(image, 33, chunk("gAMA", new byte[7])));
        reject(insert(image, 33, chunk("tRNS", new byte[6]), chunk("tRNS", new byte[6])));
        reject(insert(image, image.length - 12, chunk("tEXt", bytes("Comment\0private")), chunk("IDAT", new byte[0])));
        for (String type : new String[] {"acTL", "dSIG", "caBX", "IHDR"}) {
            reject(insert(image, 33, chunk(type, new byte[8])));
        }
        image[image.length - 13] ^= 1;
        reject(image);
    }

    @Test
    public void leavesUnknownInputAndDestinationAlone() throws IOException {
        File source = temp.newFile(), destination = temp.newFile();
        Files.write(source.toPath(), bytes("\0\0\0\030ftypisom"));
        Files.write(destination.toPath(), bytes("untouched"));
        assertNull(UploadImage.clean(source, destination));
        assertArrayEquals(bytes("untouched"), Files.readAllBytes(destination.toPath()));
    }

    private byte[] clean(byte[] input, String extension) throws IOException {
        File source = temp.newFile(), destination = temp.newFile();
        Files.write(source.toPath(), input);
        try {
            assertEquals(extension, UploadImage.clean(source, destination));
            return Files.readAllBytes(destination.toPath());
        } finally {
            assertArrayEquals(input, Files.readAllBytes(source.toPath()));
        }
    }

    private void reject(byte[] input) {
        assertThrows(IOException.class, () -> clean(input, null));
    }

    static byte[] image(String format) throws IOException {
        if (format.equals("jpg")) return jpeg(false);
        byte[] header = ByteBuffer.allocate(13).putInt(1).putInt(1).put((byte) 8).put((byte) 2).array();
        return insert(bytes("\211PNG\r\n\032\n"), 8, chunk("IHDR", header),
                chunk("IDAT", compressed("", "\0\0\0\0")), chunk("IEND", new byte[0]));
    }

    private static byte[] jpeg(boolean progressive) {
        byte[] quantization = new byte[65];
        Arrays.fill(quantization, 1, 65, (byte) 1);
        byte[] huffman = new byte[36];
        huffman[1] = huffman[19] = 1;
        huffman[18] = 0x10;
        byte[] header = insert(bytes("\377\330"), 2, segment(0xdb, quantization),
                segment(progressive ? 0xc2 : 0xc0, bytes("\10\0\1\0\1\1\1\21\0")), segment(0xc4, huffman));
        if (!progressive) {
            return insert(header, header.length, segment(0xda, bytes("\1\1\0\0\77\0")), bytes("\77\377\331"));
        }
        // Split a stuffed marker across the scan reader's buffer boundary.
        byte[] scan = new byte[8193];
        scan[8191] = (byte) 0xff;
        return insert(header, header.length, segment(0xda, bytes("\1\1\0\0\0\0")), scan,
                segment(0xda, bytes("\1\1\0\1\77\0")), bytes("\177\377\331"));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(ISO_8859_1);
    }

    private static byte[] insert(byte[] image, int at, byte[]... parts) {
        int size = image.length;
        for (byte[] part : parts) size += part.length;
        ByteBuffer result = ByteBuffer.allocate(size).put(image, 0, at);
        for (byte[] part : parts) result.put(part);
        return result.put(image, at, image.length - at).array();
    }

    private static byte[] segment(int marker, byte[]... parts) {
        byte[] data = insert(new byte[0], 0, parts);
        return ByteBuffer.allocate(data.length + 4).putShort((short) (0xff00 | marker))
                .putShort((short) (data.length + 2)).put(data).array();
    }

    private static byte[] chunk(String name, byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(bytes(name));
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length).putInt(data.length).put(bytes(name))
                .put(data).putInt((int) crc.getValue()).array();
    }

    private static byte[] compressed(String header, String value) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.write(bytes(header));
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(data)) {
            deflater.write(bytes(value));
        }
        return data.toByteArray();
    }

    private static byte[] tiff(int orientation, boolean gps) {
        ByteBuffer data = ByteBuffer.allocate(gps ? 56 : 26);
        if (gps) data.order(ByteOrder.LITTLE_ENDIAN);
        data.put(bytes(gps ? "II" : "MM")).putShort((short) 42).putInt(8).putShort((short) (gps ? 2 : 1));
        data.putShort((short) 0x112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0);
        if (gps) {
            data.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(38).putInt(0);
            data.putShort((short) 1).putShort((short) 1).putShort((short) 2).putInt(2).putInt('N').putInt(0);
        }
        return data.array();
    }
}
