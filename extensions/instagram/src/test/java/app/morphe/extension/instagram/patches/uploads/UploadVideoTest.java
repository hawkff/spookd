package app.morphe.extension.instagram.patches.uploads;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;

public final class UploadVideoTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void mp4RemovesTagsPaddingAndDatesButKeepsBothTracksAndRotation() throws IOException {
        assertClean(false, "mp4");
    }

    @Test
    public void fastStartMovKeepsWideOffsetsIccAndExtendedMediaBoxInPlace() throws IOException {
        assertClean(true, "mov");
    }

    private void assertClean(boolean mov, String extension) throws IOException {
        byte[] original = movie(mov, false);
        File source = temp.newFile(), destination = temp.newFile();
        Files.write(source.toPath(), original);
        assertEquals(extension, UploadVideo.clean(source, destination));
        assertArrayEquals(movie(mov, true), Files.readAllBytes(destination.toPath()));
        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
    }

    @Test
    public void unreferencedMediaBytesAreClearedWithoutMovingSamples() throws IOException {
        File source = temp.newFile(), destination = temp.newFile();
        byte[] extra = bytes("private GPS data");
        Files.write(source.toPath(), join(movie(false, false), box("mdat", extra)));
        UploadVideo.clean(source, destination);
        assertArrayEquals(join(movie(false, true), box("mdat", new byte[extra.length])),
                Files.readAllBytes(destination.toPath()));
    }

    @Test
    public void neverTruncatesSourceOrAnOccupiedDestination() throws IOException {
        byte[] original = movie(false, false);
        File source = temp.newFile();
        Files.write(source.toPath(), original);
        assertThrows(IOException.class, () -> UploadVideo.clean(source, source));
        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
    }

    @Test
    public void wordsInTitlesAreNotBoxTypes() throws IOException {
        File source = temp.newFile(), destination = temp.newFile();
        byte[] title = bytes("My jumbo jet");
        Files.write(source.toPath(), join(movie(false, false), box("udta", title)));
        UploadVideo.clean(source, destination);
        assertArrayEquals(join(movie(false, true), box("free", new byte[title.length])),
                Files.readAllBytes(destination.toPath()));
        reject(join(movie(false, false), box("meta", box("jumb", ints(0)))));
    }

    @Test
    public void rejectsUnknownFormatsFragmentationMetadataTracksAndProvenance() throws IOException {
        byte[] movie = movie(false, false);
        reject(change(movie, "isom", "heic"));
        reject(change(movie, "soun", "meta"));
        reject(change(movie, "avc1", "encv"));
        reject(change(movie, "udta", "mvex"));
        reject(join(movie, box("moof")));
        reject(join(movie, box("uuid", longs(0xd8fec3d61b0e483cL, 0x92975828877ec481L))));
        reject(join(movie, box("meta", box("iloc", ints(0)))));
        reject(join(movie, box("XMP_", new byte[65534], bytes("C2PA:manifest"))));
        reject(join(movie, box("udta", bytes("dcterms:provenance"))));
    }

    @Test
    public void rejectsMissingOrTruncatedBoxesAndImpossibleSampleTablesBeforeWriting() throws IOException {
        byte[] movie = movie(false, false);
        reject(new byte[0]);
        reject(Arrays.copyOf(movie, movie.length - 1));
        reject(change(movie, "moov", "skip"));
        reject(change(movie, "mdat", "free"));
        reject(change(movie, "mdhd", "free"));
        reject(change(movie, "avcC", "free"));
        reject(change(movie, "stco", "free"));
        reject(join(movie, ints(1), bytes("free"), longs(Long.MAX_VALUE)));
        reject(join(movie, ints(0), bytes("mdat")));
        reject(put(movie, "tkhd", 4, 2 << 24));
        reject(put(movie, "tkhd", 24, 0));
        reject(put(movie, "mdhd", -4, 12));
        reject(put(movie, "stco", 12, 1));
        reject(put(movie, "stsz", 16, Integer.MAX_VALUE));
        reject(put(movie, "stsc", 16, 0));
        reject(put(movie, "stts", 8, Integer.MAX_VALUE));
    }

    private void reject(byte[] data) throws IOException {
        File source = temp.newFile(), destination = temp.newFile();
        Files.write(source.toPath(), data);
        assertThrows(IOException.class, () -> UploadVideo.clean(source, destination));
        assertEquals(0, destination.length());
    }

    private static byte[] put(byte[] movie, String box, int offset, int value) {
        int index = new String(movie, ISO_8859_1).indexOf(box);
        return ByteBuffer.wrap(movie.clone()).putInt(index + offset, value).array();
    }

    private static byte[] change(byte[] movie, String before, String after) {
        return put(movie, before, 0, ByteBuffer.wrap(bytes(after)).getInt());
    }

    private static byte[] movie(boolean mov, boolean clean) {
        byte[] prefix = join(box("ftyp", bytes(mov ? "qt  " : "isom"), ints(0)),
                tags(clean, "free", bytes("old title")),
                tags(clean, "uuid", longs(0xbe7acfcb97a942e8L, 0x9c71999491e3afacL), bytes("<xmp>author</xmp>")));
        byte[] samples = bytes("VIDEOaudio");
        byte[] media = mov ? join(ints(1), bytes("mdat"), longs(16 + samples.length), samples) : box("mdat", samples);
        int first = prefix.length + (mov ? moov(0, true, clean).length + 16 : 8);
        byte[] moov = moov(first, mov, clean);
        return mov ? join(prefix, moov, media) : join(prefix, media, moov);
    }

    private static byte[] moov(int offset, boolean mov, boolean clean) {
        return box("moov", header("mvhd", 100, 1, 0, clean),
                tags(clean, "udta", box("©xyz", bytes("+37.3-122.0/")), box("©ART", bytes("creator"))),
                track(offset, true, mov, clean), track(offset + 5, false, mov, clean));
    }

    private static byte[] track(int offset, boolean video, boolean mov, boolean clean) {
        byte[] entry = new byte[video ? 78 : 28];
        entry[7] = 1;
        if (video && !clean) System.arraycopy(bytes("Encoder"), 0, entry, 42, 7);
        byte[] description = video ? box("avc1", entry, box("avcC", ints(1)), box("colr", bytes("prof"), UploadColorProfileTest.profile(clean)))
                : box("mp4a", entry, box("esds", ints(0)));
        byte[] tables = box("stbl", box("stsd", ints(0, 1), description), box("stts", ints(0, 1, 1, 1000)),
                box("stsc", ints(0, 1, 1, 1, 1)), box("stsz", video ? ints(0, 0, 1, 5) : ints(0, 5, 1)),
                mov ? box("co64", ints(0, 1), longs(offset)) : box("stco", ints(0, 1, offset)));
        byte[] minf = box("minf", video ? box("vmhd", ints(1, 0, 0)) : box("smhd", ints(0, 0)),
                box("dinf", box("dref", ints(0, 1), box(mov ? "alis" : "url ", ints(1)))), tables);
        byte[] handler = box("hdlr", ints(0, 0), bytes(video ? "vide" : "soun"), ints(0, 0, 0),
                clean ? new byte[6] : bytes("owner\0"));
        return box("trak", header("tkhd", 84, 0, video ? 1 : 2, clean),
                tags(clean, "meta", box("keys", bytes("com.apple.quicktime.location.ISO6709"))),
                box("mdia", header("mdhd", 24, 1, 0, clean), handler, minf));
    }

    private static byte[] header(String type, int size, int version, int id, boolean clean) {
        ByteBuffer data = ByteBuffer.allocate(size + 12 * version).putInt(version << 24);
        for (int i = 0; i < (version + 1) * 2; i++) data.putInt(clean ? 0 : 0x12345678);
        if (id == 0) data.putInt(1000);
        else data.putInt(id).putInt(0);
        if (version == 1) data.putLong(1000);
        else data.putInt(1000);
        if (id != 0) data.putInt(44, 65536).putInt(52, -65536).putInt(72, 1 << 30);
        return box(type, data.array());
    }

    private static byte[] tags(boolean clean, String type, byte[]... data) {
        return clean ? box("free", new byte[join(data).length]) : box(type, data);
    }

    private static byte[] box(String type, byte[]... data) {
        byte[] payload = join(data);
        return join(ints(payload.length + 8), bytes(type), payload);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(ISO_8859_1);
    }

    private static byte[] ints(int... values) {
        ByteBuffer bytes = ByteBuffer.allocate(values.length * 4);
        for (int value : values) bytes.putInt(value);
        return bytes.array();
    }

    private static byte[] longs(long... values) {
        ByteBuffer bytes = ByteBuffer.allocate(values.length * 8);
        for (long value : values) bytes.putLong(value);
        return bytes.array();
    }

    private static byte[] join(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) length += part.length;
        ByteBuffer bytes = ByteBuffer.allocate(length);
        for (byte[] part : parts) bytes.put(part);
        return bytes.array();
    }
}
