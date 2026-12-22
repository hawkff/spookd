package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class GalleryArchiveTest {
    private static final long NOW = 1_700_000_000_000L;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final long[] clock = {NOW};
    private GalleryDb helper;
    private SQLiteDatabase db;
    private GalleryStore store;

    @Before
    public void setUp() throws Exception {
        helper = new GalleryDb(RuntimeEnvironment.getApplication());
        db = helper.getWritableDatabase();
        store = new GalleryStore(db, tmp.newFolder("piko_gallery"), tmp.newFolder("piko_gallery_thumbs"),
                () -> clock[0]);
    }

    @After
    public void tearDown() {
        helper.close();
    }

    @Test
    public void aBackupRestoresEveryDetailAfterAClear() throws Exception {
        long post = save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "11", "22",
                "https://www.instagram.com/p/abc/", "33", 5000L), "alice", "alice_1.jpg", "photo bytes");
        store.setFavorite(false, post, true);
        clock[0] += 60_000;
        save(new GalleryItem(GalleryTab.REELS, GalleryItem.VIDEO, null, null, null, null, null, null),
                "bob/reels", "clip.mp4", "video bytes");
        byte[] backup = backup();

        assertTrue(store.deleteAll());
        clock[0] += 3_600_000;
        GalleryArchive.Result result = restore(backup);

        assertEquals(2, result.imported);
        assertEquals(0, result.duplicates);
        assertEquals(0, result.failed);
        List<GalleryStore.Entry> entries = store.list(null, null, false, null, GalleryStore.SORT_OLDEST);
        assertEquals(2, entries.size());
        GalleryStore.Entry photo = entries.get(0);
        assertEquals(GalleryTab.POSTS, photo.item.tab);
        assertEquals(GalleryItem.PHOTO, photo.item.kind);
        assertEquals("alice", photo.item.ownerUsername);
        assertEquals("11", photo.item.ownerId);
        assertEquals("22", photo.item.mediaId);
        assertEquals("https://www.instagram.com/p/abc/", photo.item.link);
        assertEquals("33", photo.item.accountId);
        assertEquals(Long.valueOf(5000L), photo.item.takenAt);
        assertEquals("alice", photo.subFolder);
        assertEquals("alice_1.jpg", photo.fileName);
        assertEquals(NOW, photo.savedAt);
        assertTrue(photo.favorite);
        assertEquals("photo bytes", read(photo.file));
        GalleryStore.Entry video = entries.get(1);
        assertEquals(GalleryTab.REELS, video.item.tab);
        assertEquals(GalleryItem.VIDEO, video.item.kind);
        assertNull(video.item.ownerUsername);
        assertNull(video.item.mediaId);
        assertNull(video.item.takenAt);
        assertEquals("bob/reels", video.subFolder);
        assertEquals(NOW + 60_000, video.savedAt);
        assertFalse(video.favorite);
        assertEquals("video bytes", read(video.file));
    }

    @Test
    public void instantFilesRoundTripWithTheirSourceAndOriginalAccount() throws Exception {
        save(new GalleryItem(GalleryTab.INSTANTS, GalleryItem.PHOTO, "alice", "11", "101", null, "33", 5000L),
                "Instants", "Instant_33_101.jpg", "retained bytes");
        byte[] backup = backup();
        assertTrue(store.deleteAll());
        GalleryArchive.Result result = restore(backup);
        assertEquals(1, result.imported);
        GalleryStore.Entry entry = store.list(GalleryTab.INSTANTS).get(0);
        assertEquals("instants", entry.source);
        assertEquals("33", entry.item.accountId);
        assertEquals("11", entry.item.ownerId);
        assertEquals("retained bytes", read(entry.file));
    }

    @Test
    public void identicalInstantBytesKeepBothAccountsThroughBackupAndMerge() throws Exception {
        save(instant("33"), "Instants", "33_101.jpg", "same bytes");
        save(instant("44"), "Instants", "44_101.jpg", "same bytes");
        byte[] backup = backup();
        assertTrue(store.deleteAll());
        GalleryArchive.Result restored = restore(backup);
        assertEquals(2, restored.imported);
        assertEquals(0, restored.duplicates);
        assertEquals(2, store.list(GalleryTab.INSTANTS).size());
        assertTrue(store.hasCapture("33", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        assertTrue(store.hasCapture("44", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        GalleryArchive.Result again = restore(backup);
        assertEquals(0, again.imported);
        assertEquals(2, again.duplicates);
    }

    @Test
    public void importingAnInstantDoesNotCollapseIntoAnotherAccountsExistingRecord() throws Exception {
        save(instant("33"), "Instants", "33_101.jpg", "same bytes");
        byte[] backup = backup();
        assertTrue(store.deleteAll());
        save(instant("44"), "Instants", "44_101.jpg", "same bytes");
        GalleryArchive.Result result = restore(backup);
        assertEquals(1, result.imported);
        assertEquals(0, result.duplicates);
        assertEquals(2, store.list(GalleryTab.INSTANTS).size());
    }

    @Test
    public void anUnknownInstantAccountStaysUnknownAndDoesNotMatchAKnownAccount() throws Exception {
        save(instant(null), "Instants", "unknown_101.jpg", "same bytes");
        byte[] backup = backup();
        assertTrue(store.deleteAll());
        save(instant("44"), "Instants", "44_101.jpg", "same bytes");
        assertEquals(1, restore(backup).imported);
        assertTrue(store.hasCapture(null, "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        assertEquals(1, restore(backup).duplicates);
    }

    private static GalleryItem instant(String account) {
        return new GalleryItem(GalleryTab.INSTANTS, GalleryItem.PHOTO, "alice", "11", "101", null, account, 5000L);
    }

    @Test
    public void anInstantBackupRequiresANonblankMediaIdButManualArchivesDoNot() throws Exception {
        JSONObject missing = item("a.jpg").put("tab", "instants");
        assertLeftOut(missing);
        assertLeftOut(item("a.jpg").put("tab", "instants").put("mediaId", JSONObject.NULL));
        for (String id : new String[]{"", " \t", "\u2002"}) {
            assertLeftOut(item("a.jpg").put("tab", "instants").put("mediaId", id));
        }
        assertEquals(0, GalleryArchive.parse(manifest(item("manual.jpg"))).invalid);
        byte[] malformed = zip(entries(GalleryArchive.MANIFEST, manifest(missing), "media/a.jpg", "bytes"));
        assertEquals(0, restore(malformed).imported);
        assertEquals(0, restore(malformed).imported);
        assertEquals(0, store.totals()[0]);
    }

    @Test
    public void aCapturePublishedDuringImportCopyPreservesADifferentVariant() throws Exception {
        GalleryItem item = instant("33");
        assertFalse(store.hasCapture("33", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        File capturedPart = store.partFile();
        Files.write(capturedPart.toPath(), "live capture".getBytes(StandardCharsets.UTF_8));
        long captureEpoch = GalleryStore.captureEpoch();
        InputStream copying = new FilterInputStream(stream("archive bytes")) {
            boolean first = true;
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                if (first) {
                    first = false;
                    assertTrue(store.publishCapture(capturedPart, item, "Instants", "captured.jpg",
                            GalleryStore.Conflict.SKIP, captureEpoch) > 0);
                }
                return super.read(buffer, offset, length);
            }
        };
        GalleryArchive.Duplicates duplicates = new GalleryArchive.Duplicates(Collections.emptyList());
        assertTrue(GalleryArchive.add(store, duplicates, store.clearEpoch(), copying, item,
                "Instants", "restored.jpg", NOW - 1000, GalleryArchive.MAX_FILE_BYTES) > 0);
        List<GalleryStore.Entry> kept = store.list(GalleryTab.INSTANTS);
        assertEquals(2, kept.size());
        assertEquals("live capture", read(kept.get(0).file));
        assertEquals("archive bytes", read(kept.get(1).file));
        assertEquals(NOW, kept.get(0).savedAt);
        assertEquals(NOW - 1000, kept.get(1).savedAt);
        assertEquals(2, store.partFile().getParentFile().listFiles().length);
        GalleryItem manual = new GalleryItem(GalleryTab.IMPORTED, GalleryItem.PHOTO,
                null, null, null, null, null, null);
        assertEquals(-1, GalleryArchive.add(store, duplicates, store.clearEpoch(), stream("archive bytes"), manual,
                "Imported", "manual.jpg", null, GalleryArchive.MAX_FILE_BYTES));
        assertTrue(GalleryArchive.add(store, duplicates, store.clearEpoch(), stream("archive bytes"), instant("44"),
                "Instants", "other-account.jpg", NOW - 1000, GalleryArchive.MAX_FILE_BYTES) > 0);
        assertEquals(NOW - 1000, store.list(GalleryTab.INSTANTS).get(1).savedAt);
    }

    @Test
    public void anEditedInstantAndItsOriginalSurviveBackupAndRepeatedRestore() throws Exception {
        save(instant("33"), "Instants", "original.jpg", "original");
        save(instant("33"), "Instants", "edited.jpg", "modified");
        assertEquals(2, store.list(GalleryTab.INSTANTS).size());
        byte[] backup = backup();
        assertTrue(store.deleteAll());
        assertEquals(2, restore(backup).imported);
        List<String> contents = new ArrayList<>();
        for (GalleryStore.Entry entry : store.list(GalleryTab.INSTANTS)) contents.add(read(entry.file));
        assertEquals(2, contents.size());
        assertTrue(contents.contains("original"));
        assertTrue(contents.contains("modified"));
        GalleryArchive.Result repeated = restore(backup);
        assertEquals(0, repeated.imported);
        assertEquals(2, repeated.duplicates);
        assertEquals(2, store.list(GalleryTab.INSTANTS).size());
    }

    @Test
    public void anIdenticalCapturePublishedDuringImportCopyIsSkippedAtomically() throws Exception {
        GalleryItem item = instant("33");
        File capturedPart = store.partFile();
        Files.write(capturedPart.toPath(), "archive bytes".getBytes(StandardCharsets.UTF_8));
        long epoch = GalleryStore.captureEpoch();
        InputStream copying = new FilterInputStream(stream("archive bytes")) {
            boolean first = true;
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                if (first) {
                    first = false;
                    assertTrue(store.publishCapture(capturedPart, item, "Instants", "captured.jpg",
                            GalleryStore.Conflict.SKIP, epoch) > 0);
                }
                return super.read(buffer, offset, length);
            }
        };
        GalleryArchive.Duplicates duplicates = new GalleryArchive.Duplicates(Collections.emptyList());
        assertEquals(-1, GalleryArchive.add(store, duplicates,
                store.clearEpoch(), copying, item, "Instants", "restored.jpg", NOW - 1000, GalleryArchive.MAX_FILE_BYTES));
        GalleryItem manual = new GalleryItem(GalleryTab.IMPORTED, GalleryItem.PHOTO,
                null, null, null, null, null, null);
        assertEquals(-1, GalleryArchive.add(store, duplicates, store.clearEpoch(), stream("archive bytes"), manual,
                "Imported", "manual.jpg", null, GalleryArchive.MAX_FILE_BYTES));
        assertTrue(store.list(GalleryTab.IMPORTED).isEmpty());
        List<GalleryStore.Entry> kept = store.list(GalleryTab.INSTANTS);
        assertEquals(1, kept.size());
        assertEquals("archive bytes", read(kept.get(0).file));
        assertEquals(NOW, kept.get(0).savedAt);
        assertEquals(1, store.partFile().getParentFile().listFiles().length);
    }

    @Test
    public void importingAgainSkipsItemsByMediaIdOrIdenticalBytes() throws Exception {
        save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", null, "22", null, null, null),
                null, "a.jpg", "with media id");
        save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, null, null, null, null, null, null),
                null, "b.jpg", "without media id");
        byte[] backup = backup();

        GalleryArchive.Result result = restore(backup);

        assertEquals(0, result.imported);
        assertEquals(2, result.duplicates);
        assertEquals(0, result.failed);
        assertEquals(2, store.totals()[0]);
    }

    @Test
    public void aVideoItsAudioAndItsCoverWithOneMediaIdAreAllRestored() throws Exception {
        save(new GalleryItem(GalleryTab.REELS, GalleryItem.VIDEO, "alice", null, "7", null, null, null),
                null, "clip.mp4", "video");
        save(new GalleryItem(GalleryTab.REELS, GalleryItem.AUDIO, "alice", null, "7", null, null, null),
                null, "clip.m4a", "audio");
        save(new GalleryItem(GalleryTab.REELS, GalleryItem.PHOTO, "alice", null, "7", null, null, null),
                null, "clip.jpg", "cover");
        byte[] backup = backup();
        assertTrue(store.deleteAll());

        GalleryArchive.Result first = restore(backup);
        GalleryArchive.Result again = restore(backup);

        assertEquals(3, first.imported);
        assertEquals(0, first.duplicates);
        assertEquals(0, again.imported);
        assertEquals(3, again.duplicates);
        assertEquals(3, store.totals()[0]);
    }

    @Test
    public void duplicatesCompareBytesOnlyAgainstFilesOfTheSameSize() throws Exception {
        save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, null, null, null, null, null, null),
                null, "a.jpg", "abcd");
        save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, null, null, null, null, null, null),
                null, "gone.jpg", "wxyz12");
        List<GalleryStore.Entry> entries = store.list(null, null, false, null, GalleryStore.SORT_OLDEST);
        assertTrue(entries.get(1).file.delete());
        GalleryArchive.Duplicates duplicates = new GalleryArchive.Duplicates(entries);

        assertTrue(duplicates.contains(4, hash("abcd")));
        assertFalse(duplicates.contains(4, hash("abce")));
        // A gallery file that cannot be read is no duplicate.
        assertFalse(duplicates.contains(6, hash("wxyz12")));
        assertFalse(duplicates.contains(5, hash("new!!")));
        duplicates.add(5, hash("new!!"));
        assertTrue(duplicates.contains(5, hash("new!!")));
    }

    @Test
    public void aDamagedOrForeignFileImportsNothing() throws Exception {
        String valid = manifest(item("a.jpg"));
        assertInvalid("not a zip".getBytes(StandardCharsets.UTF_8));
        assertInvalid(zip(entries("media/a.jpg", "x", GalleryArchive.MANIFEST, valid)));
        assertInvalid(zip(entries(GalleryArchive.MANIFEST, "{not json", "media/a.jpg", "x")));
        assertInvalid(zip(entries(GalleryArchive.MANIFEST,
                new JSONObject(valid).put("schema", 2).toString(), "media/a.jpg", "x")));
        assertInvalid(zip(entries(GalleryArchive.MANIFEST, "{\"schema\":1}", "media/a.jpg", "x")));
        assertInvalid(zip(entries(GalleryArchive.MANIFEST, manifest(item("a.jpg"), item("a.jpg")),
                "media/a.jpg", "x")));
        assertEquals(0, store.totals()[0]);
    }

    @Test
    public void unsafeOrUnknownItemsAreLeftOut() throws Exception {
        assertEquals(0, GalleryArchive.parse(manifest(item("a.jpg"))).invalid);
        assertLeftOut(item("../a.jpg"));
        assertLeftOut(item("a/b.jpg"));
        assertLeftOut(item("a.jpg").put("fileName", "../a.jpg"));
        assertLeftOut(item("a.jpg").put("fileName", "a.exe"));
        assertLeftOut(item("a.jpg").put("subFolder", "alice/../.."));
        assertLeftOut(item("a.jpg").put("subFolder", "a\\b"));
        assertLeftOut(item("a.jpg").put("tab", "secret"));
        assertLeftOut(item("a.jpg").put("kind", "program"));
        assertLeftOut(item("a.jpg").put("link", "javascript:alert(1)"));
        assertLeftOut(item("a.jpg").put("savedAt", "1"));
        JSONObject noTime = item("a.jpg");
        noTime.remove("savedAt");
        assertLeftOut(noTime);
        assertLeftOut(item("a.jpg").put("savedAt", -1));
        assertLeftOut(item("a.jpg").put("owner", 5));
        assertLeftOut(item("a.jpg").put("favorite", "yes"));
        assertLeftOut(item("a.jpg").put("fileName", "plain"));
        assertLeftOut(item("a.jpg").put("fileName", "payload.unknownextension"));
        // A stored name without a suffix and a nested subfolder are still fine.
        assertEquals(0, GalleryArchive.parse(manifest(item("a").put("fileName", "plain.MP4")
                .put("kind", GalleryItem.VIDEO).put("subFolder", "alice/stories"))).invalid);
    }

    @Test
    public void entriesOutsideTheManifestAreNeverWritten() throws Exception {
        byte[] archive = zip(entries(
                GalleryArchive.MANIFEST, manifest(item("a.jpg"), item("b.jpg"), item("../c.jpg")),
                "media/a.jpg", "first",
                "media/../c.jpg", "escape",
                "other.txt", "stray"));

        GalleryArchive.Result result = restore(archive);

        assertEquals(1, result.imported);
        assertEquals(0, result.duplicates);
        // The unsafe item, the two entries no item claims, and b.jpg, which the archive lacks.
        assertEquals(4, result.failed);
        List<GalleryStore.Entry> entries = store.list(null, null, false, null, GalleryStore.SORT_OLDEST);
        assertEquals(1, entries.size());
        assertEquals("first", read(entries.get(0).file));
        assertFalse(new File(tmp.getRoot(), "c.jpg").exists());
    }

    @Test
    public void aBackupLeavesOutWhatARestoreWouldRefuseAndSaysHowMany() throws Exception {
        GalleryItem photo = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, null, null, null, null, null, null);
        save(photo, null, "kept.jpg", "ok");
        save(photo, null, "notes.txt", "text");
        save(photo, null, "big.jpg", "123456");
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertArrayEquals(new int[]{1, 2}, GalleryArchive.write(store, out, (done, total) -> { }, 5));

        assertTrue(store.deleteAll());
        GalleryArchive.Result result = restore(out.toByteArray());
        assertEquals(1, result.imported);
        assertEquals(0, result.failed);
        assertEquals("ok", read(store.list(null, null, false, null, GalleryStore.SORT_OLDEST).get(0).file));
    }

    @Test
    public void anOversizedUnclaimedEntryStopsTheImport() throws Exception {
        byte[] archive = zip(entries(
                GalleryArchive.MANIFEST, manifest(item("a.jpg")),
                "padding.bin", "x".repeat((int) GalleryArchive.MAX_UNCLAIMED_BYTES + 1),
                "media/a.jpg", "first"));

        GalleryArchive.Result result = new GalleryArchive.Result();
        try {
            GalleryArchive.read(store, new ByteArrayInputStream(archive), result, (done, total) -> { });
            fail("Drained an unclaimed entry past its limit");
        } catch (IOException expected) {
            assertFalse(expected instanceof GalleryArchive.InvalidBackup);
        }
        assertEquals(0, result.imported);
        assertEquals(0, store.totals()[0]);
    }

    @Test
    public void entriesOverTheFileLimitStopTheImportWhetherCopiedOrSkipped() throws Exception {
        save(new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, null, null, "22", null, null, null),
                null, "saved.jpg", "s");
        // A duplicate by media id is skipped, but its data is still read only up to the limit.
        assertStopped(zip(entries(GalleryArchive.MANIFEST, manifest(item("a.jpg").put("mediaId", "22")),
                "media/a.jpg", "12345")));
        assertStopped(zip(entries(GalleryArchive.MANIFEST, manifest(item("b.jpg")), "media/b.jpg", "12345")));
        assertEquals(1, store.totals()[0]);
        // The part of the refused copy is gone too.
        File[] files = store.partFile().getParentFile().listFiles();
        assertEquals(1, files.length);
    }

    @Test
    public void aStoppedImportCountsTheItemItWasOnAndTheRestAsNotImported() throws Exception {
        byte[] archive = zip(entries(
                GalleryArchive.MANIFEST, manifest(item("a.jpg"), item("b.jpg"), item("c.jpg"), item("d.jpg")),
                "media/a.jpg", "ok",
                "media/b.jpg", "12345",
                "media/c.jpg", "c"));

        GalleryArchive.Result result = new GalleryArchive.Result();
        try {
            GalleryArchive.read(store, new ByteArrayInputStream(archive), result, (done, total) -> { }, 4);
            fail("Read an entry past the file limit");
        } catch (IOException expected) {
        }

        assertEquals(1, result.imported);
        assertEquals(0, result.duplicates);
        // b.jpg, which stopped it, then c.jpg and d.jpg, which it never reached.
        assertEquals(3, result.failed);
        assertEquals(1, store.totals()[0]);
    }

    private void assertStopped(byte[] archive) throws IOException {
        GalleryArchive.Result result = new GalleryArchive.Result();
        try {
            GalleryArchive.read(store, new ByteArrayInputStream(archive), result, (done, total) -> { }, 4);
            fail("Read an entry past the file limit");
        } catch (IOException expected) {
            assertFalse(expected instanceof GalleryArchive.InvalidBackup);
        }
        assertEquals(0, result.imported);
    }

    @Test
    public void filesFromFilesKeepAKnownNameOrGetTheirTypesSuffix() throws Exception {
        assertEquals("IMG_1.JPG", GalleryArchive.importedName("IMG_1.JPG", "jpg", GalleryItem.PHOTO));
        assertEquals("clip.mov", GalleryArchive.importedName("clip.mov", "mp4", GalleryItem.VIDEO));
        assertEquals("clip.mp4", GalleryArchive.importedName("clip", "mp4", GalleryItem.VIDEO));
        assertEquals("photo.php.jpg", GalleryArchive.importedName("photo.php", "jpg", GalleryItem.PHOTO));
        assertEquals("_.._x.png", GalleryArchive.importedName("/../x.png", "png", GalleryItem.PHOTO));
        assertEquals("imported.webp", GalleryArchive.importedName(null, "webp", GalleryItem.PHOTO));
        assertNull(GalleryArchive.importedName("notes.txt", "txt", GalleryItem.PHOTO));
        assertNull(GalleryArchive.importedName("clip.jpg", null, GalleryItem.VIDEO));
    }

    @Test
    public void aPickedFileIsAddedToImportedUnlessItsBytesAreSaved() throws Exception {
        GalleryArchive.Duplicates duplicates = new GalleryArchive.Duplicates(Collections.emptyList());
        GalleryItem item = new GalleryItem(GalleryTab.IMPORTED, GalleryItem.PHOTO, null, null, null, null, null, null);

        long id = GalleryArchive.add(store, duplicates, store.clearEpoch(), stream("picked"), item,
                GalleryArchive.IMPORTED_FOLDER, "a.jpg", null, GalleryArchive.MAX_FILE_BYTES);
        long again = GalleryArchive.add(store, duplicates, store.clearEpoch(), stream("picked"), item,
                GalleryArchive.IMPORTED_FOLDER, "b.jpg", null, GalleryArchive.MAX_FILE_BYTES);

        assertTrue(id > 0);
        assertEquals(-1, again);
        List<GalleryStore.Entry> entries = store.list("imported", null, false, null, GalleryStore.SORT_NEWEST);
        assertEquals(1, entries.size());
        assertEquals("imported", entries.get(0).source);
        assertNull(entries.get(0).item.ownerUsername);
        assertEquals(NOW, entries.get(0).savedAt);
        assertEquals("picked", read(entries.get(0).file));
    }

    private static ByteArrayInputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private long save(GalleryItem item, String subFolder, String fileName, String content) throws IOException {
        File part = store.partFile();
        Files.write(part.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return store.publish(part, item, subFolder, fileName, GalleryStore.Conflict.RENAME);
    }

    private byte[] backup() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        GalleryArchive.write(store, out, (done, total) -> { });
        return out.toByteArray();
    }

    private GalleryArchive.Result restore(byte[] archive) throws IOException {
        GalleryArchive.Result result = new GalleryArchive.Result();
        GalleryArchive.read(store, new ByteArrayInputStream(archive), result, (done, total) -> { });
        return result;
    }

    private void assertInvalid(byte[] archive) throws IOException {
        try {
            restore(archive);
            fail("Imported a file that is no backup");
        } catch (GalleryArchive.InvalidBackup expected) {
        }
    }

    private static void assertLeftOut(JSONObject item) throws Exception {
        GalleryArchive.Manifest manifest = GalleryArchive.parse(manifest(item));
        assertEquals(1, manifest.invalid);
        assertEquals(Collections.emptyMap(), manifest.items);
    }

    private static JSONObject item(String file) throws Exception {
        return new JSONObject().put("file", file).put("tab", "posts").put("kind", GalleryItem.PHOTO)
                .put("fileName", file).put("savedAt", NOW);
    }

    private static String manifest(JSONObject... items) throws Exception {
        JSONArray array = new JSONArray();
        for (JSONObject item : items) array.put(item);
        return new JSONObject().put("schema", GalleryArchive.SCHEMA).put("items", array).toString();
    }

    /** Entry names and contents, alternating, in order. */
    private static List<String[]> entries(String... namesAndContents) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < namesAndContents.length; i += 2) {
            out.add(new String[]{namesAndContents[i], namesAndContents[i + 1]});
        }
        return out;
    }

    private static byte[] zip(List<String[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (String[] entry : entries) {
                zip.putNextEntry(new ZipEntry(entry[0]));
                zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static String hash(String content) throws IOException {
        return GalleryArchive.hash(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
