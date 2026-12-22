package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class GalleryStoreTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final GalleryItem POST = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO,
            "alice", "11", "22", "https://www.instagram.com/p/abc/", "33", 5000L);

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final long[] clock = {NOW};
    private GalleryDb helper;
    private SQLiteDatabase db;
    private File dir;
    private File thumbs;
    private GalleryStore store;

    @Before
    public void setUp() throws Exception {
        // A fresh helper per test; the singleton would keep an earlier test's context.
        helper = new GalleryDb(RuntimeEnvironment.getApplication());
        db = helper.getWritableDatabase();
        dir = tmp.newFolder("piko_gallery");
        thumbs = tmp.newFolder("piko_gallery_thumbs");
        restart();
    }

    @After
    public void tearDown() {
        helper.close();
    }

    /** A new process: the next store recovers the same directory and database again. */
    private void restart() {
        store = new GalleryStore(db, dir, thumbs, () -> clock[0]);
    }

    @Test
    public void instantDedupIsDurableAndScopedToSourceAndFrozenAccount() throws Exception {
        GalleryItem first = instant("33", "101");
        long epoch = GalleryStore.captureEpoch();
        assertTrue(store.publishCapture(part("photo bytes"), first, "Instants", "33_101.jpg",
                GalleryStore.Conflict.SKIP, epoch) > 0);
        restart();
        assertTrue(store.hasCapture("33", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        assertFalse(store.hasCapture("44", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        assertFalse(store.hasCapture("33", "101", GalleryTab.POSTS, GalleryItem.PHOTO));
        assertEquals(-1, store.publishCapture(part("duplicate"), first, "Instants", "renamed.jpg",
                GalleryStore.Conflict.SKIP, epoch));
        assertTrue(store.publishCapture(part("other account"), instant("44", "101"), "Instants", "44_101.jpg",
                GalleryStore.Conflict.SKIP, epoch) > 0);
        List<GalleryStore.Entry> entries = store.list(GalleryTab.INSTANTS);
        assertEquals(2, entries.size());
        assertEquals("44", entries.get(0).item.accountId);
        assertEquals("33", entries.get(1).item.accountId);
        assertEquals("photo bytes", read(entries.get(1).file));
        assertEquals("alice", entries.get(1).item.ownerUsername);
        assertEquals("11", entries.get(1).item.ownerId);
    }

    @Test
    public void accountScopedInstantsShowOnlyThatAccountAndAnUnknownAccountShowsNothing() throws Exception {
        store.publish(part("mine"), instant("33", "101"), "Instants", "33.jpg", GalleryStore.Conflict.RENAME);
        store.publish(part("other"), instant("44", "101"), "Instants", "44.jpg", GalleryStore.Conflict.RENAME);
        List<GalleryStore.Entry> mine = store.list("instants", null, false, null,
                GalleryStore.SORT_NEWEST, true, "33", Collections.emptySet());
        assertEquals(1, mine.size());
        assertEquals("33", mine.get(0).item.accountId);
        assertTrue(store.list("instants", null, false, null, GalleryStore.SORT_NEWEST,
                true, null, Collections.emptySet()).isEmpty());
        assertEquals(2, store.list("instants", null, false, null, GalleryStore.SORT_NEWEST,
                false, null, Collections.emptySet()).size());
    }

    @Test
    public void explicitDeleteCancelsQueuedCapturesButNotOrdinaryDownloads() throws Exception {
        long id = publish("alice", "old.jpg", false);
        long captureEpoch = GalleryStore.captureEpoch();
        long manualEpoch = store.clearEpoch();
        assertTrue(store.delete(id));
        File pending = part("late capture");
        try {
            store.publishCapture(pending, instant("33", "102"), "Instants", "102.jpg",
                    GalleryStore.Conflict.SKIP, captureEpoch);
            fail("Explicit deletion must cancel a capture frozen before it");
        } catch (IOException expected) {
        }
        assertFalse(pending.exists());
        assertTrue(store.list(GalleryTab.INSTANTS).isEmpty());
        assertTrue(store.publish(part("manual"), POST, null, "manual.jpg", GalleryStore.Conflict.SKIP,
                manualEpoch) > 0);
    }

    @Test
    public void clearCancelsCapturesThatHaveNotStartedDownloading() throws Exception {
        long epoch = GalleryStore.captureEpoch();
        assertTrue(store.deleteAll());
        File queued = part("queued before clear");
        try {
            store.publishCapture(queued, instant("33", "103"), "Instants", "103.jpg",
                    GalleryStore.Conflict.SKIP, epoch);
            fail();
        } catch (IOException expected) {
        }
        assertFalse(queued.exists());
        assertEquals(0, store.totals()[0]);
    }

    @Test
    public void automaticCleanupDoesNotCancelOtherQueuedCaptures() throws Exception {
        publish("alice", "old.jpg", false);
        long epoch = GalleryStore.captureEpoch();
        assertEquals(1, store.prune(0, 1, NOW));
        assertEquals(epoch, GalleryStore.captureEpoch());
        assertTrue(store.publishCapture(part("kept"), instant("33", "104"), "Instants", "104.jpg",
                GalleryStore.Conflict.SKIP, epoch) > 0);
    }

    private static GalleryItem instant(String account, String id) {
        return new GalleryItem(GalleryTab.INSTANTS, GalleryItem.PHOTO, "alice", "11", id, null, account, 5000L);
    }

    @Test
    public void aDownloadStartedBeforeAClearIsNotPublished() throws Exception {
        long started = store.clearEpoch();
        File part = part("abc");
        assertTrue(store.deleteAll());

        try {
            store.publish(part, POST, "alice", "alice_1.JPG", GalleryStore.Conflict.RENAME, started);
            fail("A download started before the clear must not publish");
        } catch (IOException expected) {
            // Reported as a failure, not as a name conflict.
        }
        assertFalse(part.exists());
        assertTrue(store.list(GalleryTab.POSTS).isEmpty());

        File later = part("def");
        assertTrue(store.publish(later, POST, "alice", "alice_2.JPG", GalleryStore.Conflict.RENAME,
                store.clearEpoch()) > 0);
        assertEquals(1, store.totals()[0]);
        assertEquals(3, store.totals()[1]);
    }

    @Test
    public void publishInsertsRowAndMovesPartToItsFile() throws Exception {
        File part = part("abc");
        assertEquals(dir, part.getParentFile());
        assertTrue(part.getName().endsWith(GalleryStore.PART));

        long id = store.publish(part, POST, "alice", "alice_1.JPG", GalleryStore.Conflict.RENAME);

        assertFalse(part.exists());
        List<GalleryStore.Entry> entries = store.list(GalleryTab.POSTS);
        assertEquals(1, entries.size());
        GalleryStore.Entry entry = entries.get(0);
        assertEquals(id, entry.id);
        String base = part.getName().substring(0, part.getName().length() - 5);
        assertEquals(new File(dir, base + ".jpg"), entry.file);
        assertEquals("abc", read(entry.file));
        assertEquals("alice_1.JPG", entry.fileName);
        assertEquals("alice", entry.subFolder);
        assertEquals(NOW, entry.savedAt);
        assertEquals(3, entry.sizeBytes);
        assertNull(entry.durationMs);
        assertEquals(GalleryTab.POSTS, entry.item.tab);
        assertEquals(GalleryItem.PHOTO, entry.item.kind);
        assertEquals("alice", entry.item.ownerUsername);
        assertEquals("11", entry.item.ownerId);
        assertEquals("22", entry.item.mediaId);
        assertEquals("https://www.instagram.com/p/abc/", entry.item.link);
        assertEquals("33", entry.item.accountId);
        assertEquals(Long.valueOf(5000), entry.item.takenAt);
        assertTrue(store.list(GalleryTab.REELS).isEmpty());
    }

    @Test
    public void failedMoveDeletesRowAndPart() throws Exception {
        File part = part("abc");
        String base = part.getName().substring(0, part.getName().length() - 5);
        File blocker = new File(dir, base + ".jpg");
        assertTrue(blocker.mkdir());
        assertTrue(new File(blocker, "child").createNewFile());

        try {
            store.publish(part, POST, "alice", "a.jpg", GalleryStore.Conflict.RENAME);
            fail();
        } catch (IOException expected) {
        }

        assertFalse(part.exists());
        assertEquals(0, rows());
    }

    @Test
    public void unsafeExtensionIsDropped() throws Exception {
        File part = part("abc");
        store.publish(part, POST, "alice", "a.b/../c", GalleryStore.Conflict.RENAME);
        String base = part.getName().substring(0, part.getName().length() - 5);
        assertEquals(new File(dir, base), store.list(GalleryTab.POSTS).get(0).file);
    }

    @Test
    public void recoveryDeletesLeftoverParts() throws Exception {
        File kept = file(publish("alice", "a.jpg", false));
        File leftover = new File(dir, "crashed.part");
        write(leftover, "half");
        restart();

        assertEquals(1, store.list(GalleryTab.POSTS).size());
        assertFalse(leftover.exists());
        assertTrue(kept.exists());
    }

    @Test
    public void recoveryDeletesFilesWithoutRows() throws Exception {
        File kept = file(publish("alice", "a.jpg", false));
        File orphan = new File(dir, "orphan.jpg");
        write(orphan, "x");
        restart();

        store.partFile();
        assertFalse(orphan.exists());
        assertTrue(kept.exists());
    }

    @Test
    public void recoveryDeletesRowsWithoutFiles() throws Exception {
        long kept = publish("alice", "a.jpg", false);
        // A crash between the insert and the move leaves a row without its file.
        ContentValues values = new ContentValues();
        values.put("file", "lost.jpg");
        values.put("tab", "posts");
        values.put("kind", "photo");
        values.put("file_name", "b.jpg");
        values.put("sub_folder", "alice");
        values.put("saved_at", NOW);
        values.put("size_bytes", 1);
        long lost = db.insertOrThrow("gallery_items", null, values);
        File thumb = new File(thumbs, "lost.jpg.jpg");
        write(thumb, "t");
        restart();

        assertFalse(store.exists("alice", "b.jpg"));
        assertEquals(Collections.singletonList(kept), ids(store.list(GalleryTab.POSTS)));
        assertFalse(thumb.exists());
    }

    @Test
    public void recoveryRunsOncePerProcess() throws Exception {
        File part = store.partFile();
        write(part, "in progress");
        store.list(GalleryTab.POSTS);
        assertTrue(part.exists());
    }

    @Test
    public void renamePolicyAddsANewItemEachTime() throws Exception {
        long first = publish("alice", "a.jpg", false);
        long second = publish("alice", "a.jpg", false);

        assertEquals(Arrays.asList(second, first), ids(store.list(GalleryTab.POSTS)));
        assertTrue(file(first).exists());
        assertTrue(file(second).exists());
    }

    @Test
    public void skipPolicySeesItemsBySubfolderAndName() throws Exception {
        assertFalse(store.exists("alice", "a.jpg"));
        publish("alice", "a.jpg", false);
        publish(null, "b.jpg", false);

        assertTrue(store.exists("alice", "a.jpg"));
        assertFalse(store.exists("bob", "a.jpg"));
        assertFalse(store.exists("alice", "b.jpg"));
        assertTrue(store.exists(null, "b.jpg"));
        assertFalse(store.exists(null, "a.jpg"));
    }

    @Test
    public void overwritePolicyReplacesFileRowAndThumbnail() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File original = file(id);
        File thumb = thumb(original);
        write(thumb, "t");
        clock[0] = NOW + 1000;

        File part = part("newer");
        String base = part.getName().substring(0, part.getName().length() - 5);
        assertEquals(id, store.publish(part, POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE));

        List<GalleryStore.Entry> entries = store.list(GalleryTab.POSTS);
        assertEquals(1, entries.size());
        assertEquals(new File(dir, base + ".jpg"), entries.get(0).file);
        assertEquals("newer", read(entries.get(0).file));
        assertEquals(5, entries.get(0).sizeBytes);
        assertEquals(NOW + 1000, entries.get(0).savedAt);
        assertFalse(part.exists());
        assertFalse(original.exists());
        assertFalse(thumb.exists());
    }

    @Test
    public void overwriteReplacesAllMetadataWithTheIncomingItem() throws Exception {
        long id = publish("alice", "a.jpg", false);
        GalleryItem story = new GalleryItem(GalleryTab.STORIES, GalleryItem.PHOTO, "alice", null,
                "99", "https://www.instagram.com/stories/alice/99/", "44", null);

        assertEquals(id, store.publish(part("story"), story, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE));

        assertTrue(store.list(GalleryTab.POSTS).isEmpty());
        List<GalleryStore.Entry> entries = store.list(GalleryTab.STORIES);
        assertEquals(1, entries.size());
        GalleryItem saved = entries.get(0).item;
        assertEquals(id, entries.get(0).id);
        assertEquals(GalleryTab.STORIES, saved.tab);
        assertEquals("alice", saved.ownerUsername);
        assertNull(saved.ownerId);
        assertEquals("99", saved.mediaId);
        assertEquals("https://www.instagram.com/stories/alice/99/", saved.link);
        assertEquals("44", saved.accountId);
        assertNull(saved.takenAt);
    }

    @Test
    public void failedOverwriteKeepsTheOriginalItem() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File original = file(id);
        db.execSQL("CREATE TRIGGER fail_update BEFORE UPDATE ON gallery_items"
                + " BEGIN SELECT RAISE(ABORT, 'disk full'); END");
        clock[0] = NOW + 1000;
        File part = part("newer");
        String base = part.getName().substring(0, part.getName().length() - 5);

        try {
            store.publish(part, POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE);
            fail();
        } catch (RuntimeException expected) {
        }

        assertFalse(part.exists());
        assertFalse(new File(dir, base + ".jpg").exists());
        List<GalleryStore.Entry> entries = store.list(GalleryTab.POSTS);
        assertEquals(1, entries.size());
        assertEquals(original, entries.get(0).file);
        assertEquals("content", read(original));
        assertEquals(7, entries.get(0).sizeBytes);
        assertEquals(NOW, entries.get(0).savedAt);
    }

    @Test
    public void overwriteWithoutAMatchAddsANewItem() throws Exception {
        long first = publish("alice", "a.jpg", false);
        long second = publish("alice", "b.jpg", true);

        assertEquals(Arrays.asList(second, first), ids(store.list(GalleryTab.POSTS)));
    }

    @Test
    public void deleteRemovesRowFileAndThumbnail() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File file = file(id);
        File thumb = thumb(file);
        write(thumb, "t");

        assertTrue(store.delete(id));
        assertFalse(store.delete(id));
        assertEquals(0, rows());
        assertFalse(file.exists());
        assertFalse(thumb.exists());
    }

    @Test
    public void deleteDuringThumbnailDecodeLeavesNoThumbnail() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File file = file(id);
        File thumb = thumb(file);
        CountDownLatch decoding = new CountDownLatch(1);
        CountDownLatch deleted = new CountDownLatch(1);
        Object[] result = new Object[1];
        Thread worker = new Thread(() -> {
            try {
                decoding.countDown();
                // The decode is still running when the delete lands.
                assertTrue(deleted.await(10, TimeUnit.SECONDS));
                result[0] = store.writeThumb(id, file, out -> {
                    try {
                        out.write(1);
                        return true;
                    } catch (IOException e) {
                        return false;
                    }
                });
            } catch (Throwable t) {
                result[0] = t;
            }
        });
        worker.start();
        assertTrue(decoding.await(10, TimeUnit.SECONDS));
        assertTrue(store.delete(id));
        deleted.countDown();
        worker.join(10_000);

        assertEquals(Boolean.FALSE, result[0]);
        assertFalse(thumb.exists());
    }

    @Test
    public void thumbnailOfTheCurrentFileIsWrittenAndAReplacedOneIsNot() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File old = file(id);
        File thumb = thumb(old);
        assertTrue(store.writeThumb(id, old, out -> true));
        assertTrue(thumb.exists());

        assertEquals(id, store.publish(part("new"), POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE));
        assertFalse(thumb.exists());
        assertFalse(store.writeThumb(id, old, out -> true));
        assertFalse(thumb.exists());
    }

    @Test
    public void recoveryDropsThumbnailsWithoutARow() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File kept = thumb(file(id));
        // Named as before thumbnails were keyed by file.
        File orphan = new File(thumbs, id + ".jpg");
        write(kept, "t");
        write(orphan, "t");

        restart();
        store.list(GalleryTab.POSTS);

        assertTrue(kept.exists());
        assertFalse(orphan.exists());
    }

    @Test
    public void simultaneousSkipRequestsOfOneNameSaveOneItem() throws Exception {
        File[] parts = {part("one"), part("two")};
        long[] ids = new long[2];
        Throwable[] failures = new Throwable[2];
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[2];
        for (int i = 0; i < 2; i++) {
            int index = i;
            threads[i] = new Thread(() -> {
                try {
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    ids[index] = store.publish(parts[index], POST, "alice", "a.jpg", GalleryStore.Conflict.SKIP);
                } catch (Throwable t) {
                    failures[index] = t;
                }
            });
            threads[i].start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join(10_000);

        assertNull(failures[0]);
        assertNull(failures[1]);
        assertEquals(1, rows());
        assertTrue((ids[0] == -1) != (ids[1] == -1));
        assertFalse(parts[0].exists());
        assertFalse(parts[1].exists());
    }

    @Test
    public void overLimitsByAge() {
        List<long[]> rows = Arrays.asList(row(1, NOW - 10 * DAY, 1), row(2, NOW - 8 * DAY, 1),
                row(3, NOW - 7 * DAY, 1), row(4, NOW - DAY, 1));
        assertEquals(Arrays.asList(1L, 2L), GalleryStore.overLimits(rows, 7, 0, NOW));
    }

    @Test
    public void overLimitsBySize() {
        List<long[]> rows = Arrays.asList(row(1, NOW - 3, 40), row(2, NOW - 2, 30),
                row(3, NOW - 1, 20));
        assertEquals(Collections.singletonList(1L), GalleryStore.overLimits(rows, 0, 50, NOW));
        assertEquals(Collections.emptyList(), GalleryStore.overLimits(rows, 0, 90, NOW));
        assertEquals(Arrays.asList(1L, 2L, 3L), GalleryStore.overLimits(rows, 0, 10, NOW));
    }

    @Test
    public void overLimitsByAgeAndSize() {
        List<long[]> rows = Arrays.asList(row(1, NOW - 9 * DAY, 50), row(2, NOW - 8 * DAY, 1),
                row(3, NOW - DAY, 30), row(4, NOW, 20));
        // Size alone would drop only 1; age also drops 2.
        assertEquals(Arrays.asList(1L, 2L), GalleryStore.overLimits(rows, 7, 60, NOW));
        // Age alone would drop 1 and 2; size also drops 3.
        assertEquals(Arrays.asList(1L, 2L, 3L), GalleryStore.overLimits(rows, 7, 40, NOW));
    }

    @Test
    public void overLimitsOff() {
        List<long[]> rows = Arrays.asList(row(1, 0, Long.MAX_VALUE / 2), row(2, NOW, 1));
        assertEquals(Collections.emptyList(), GalleryStore.overLimits(rows, 0, 0, NOW));
    }

    @Test
    public void pruneDeletesOldestDownloadsAndTheirFiles() throws Exception {
        clock[0] = NOW - 10 * DAY;
        long old = publish("alice", "old.jpg", false);
        File oldFile = file(old);
        clock[0] = NOW - DAY;
        long recent = publish("alice", "recent.jpg", false);

        assertEquals(0, store.prune(0, 0, NOW));
        assertEquals(1, store.prune(7, 0, NOW));

        assertEquals(Collections.singletonList(recent), ids(store.list(GalleryTab.POSTS)));
        assertFalse(oldFile.exists());
        assertEquals(1, store.prune(0, 1, NOW));
        assertEquals(0, rows());
    }

    @Test
    public void deleteOfTheSeenFileRemovesTheItem() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File seen = file(id);
        File thumb = thumb(seen);
        write(thumb, "t");

        assertTrue(store.delete(id, seen));
        assertEquals(0, rows());
        assertFalse(seen.exists());
        assertFalse(thumb.exists());
        assertFalse(store.delete(id, seen));
    }

    @Test
    public void deleteOfAnOverwrittenFileKeepsTheNewItem() throws Exception {
        long id = publish("alice", "a.jpg", false);
        File seen = file(id);
        assertEquals(id, store.publish(part("newer"), POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE));
        File current = file(id);
        File thumb = thumb(current);
        write(thumb, "t");

        assertFalse(store.delete(id, seen));
        assertEquals(Collections.singletonList(id), ids(store.list(GalleryTab.POSTS)));
        assertEquals("newer", read(current));
        assertTrue(thumb.exists());
    }

    @Test
    public void hasMediaFindsAnItemByItsMediaIdWhateverItsName() throws Exception {
        // Saved earlier by a manual download under another name.
        store.publish(part("manual"), story("101"), null, "alice_101_1080p.jpg", GalleryStore.Conflict.RENAME);

        assertTrue(store.hasMedia("101"));
        assertFalse(store.hasMedia("102"));
        assertFalse(store.hasMedia(null));
        restart();
        assertTrue(store.hasMedia("101"));
    }

    @Test
    public void distinctStoriesWithAutoSaveNamesAreNeverSkippedOrReplacedUnderAnyPolicy() throws Exception {
        // StoryAutoSaveTest: the names auto-save gives two stories of one owner under the template {username}.
        for (GalleryStore.Conflict conflict : GalleryStore.Conflict.values()) {
            String subFolder = conflict.name();
            long first = store.publish(part("one"), story("101"), subFolder, "alice_101.jpg", conflict);
            long second = store.publish(part("two"), story("102"), subFolder, "alice_102.jpg", conflict);

            assertTrue(conflict + " kept the first", first != -1);
            assertTrue(conflict + " kept the second", second != -1 && second != first);
        }
        List<GalleryStore.Entry> entries = store.list(GalleryTab.STORIES);
        assertEquals(6, entries.size());
        for (GalleryStore.Entry entry : entries) {
            assertEquals("101".equals(entry.item.mediaId) ? "one" : "two", read(entry.file));
        }
    }

    @Test
    public void aRepeatedStoryIsSkippedByItsMediaIdAndItsName() throws Exception {
        long id = store.publish(part("one"), story("101"), null, "alice_101.jpg", GalleryStore.Conflict.SKIP);
        File again = part("again");

        assertTrue(store.hasMedia("101"));
        assertEquals(-1, store.publish(again, story("101"), null, "alice_101.jpg", GalleryStore.Conflict.SKIP));
        assertFalse(again.exists());
        List<GalleryStore.Entry> entries = store.list(GalleryTab.STORIES);
        assertEquals(1, entries.size());
        assertEquals(id, entries.get(0).id);
        assertEquals("one", read(entries.get(0).file));
    }

    @Test
    public void listFiltersAndSortsInTheDatabase() throws Exception {
        long bob = saved(GalleryTab.REELS, GalleryItem.VIDEO, "Bob", "12345");
        long unknown = saved(GalleryTab.POSTS, GalleryItem.PHOTO, null, "1");
        long alice = saved(GalleryTab.POSTS, GalleryItem.PHOTO, "alice_x", "12");
        long aliceVideo = saved(GalleryTab.STORIES, GalleryItem.VIDEO, "alicex", "123");

        assertEquals(Arrays.asList(aliceVideo, alice, unknown, bob),
                ids(store.list(null, null, false, null, GalleryStore.SORT_NEWEST)));
        assertEquals(Arrays.asList(bob, unknown, alice, aliceVideo),
                ids(store.list(null, null, false, null, GalleryStore.SORT_OLDEST)));
        assertEquals(Arrays.asList(bob, aliceVideo, alice, unknown),
                ids(store.list(null, null, false, null, GalleryStore.SORT_SIZE)));
        assertEquals(Arrays.asList(alice, aliceVideo, bob, unknown),
                ids(store.list(null, null, false, null, GalleryStore.SORT_USERNAME)));
        assertEquals(Arrays.asList(alice, unknown),
                ids(store.list("posts", null, false, null, GalleryStore.SORT_NEWEST)));
        assertEquals(Arrays.asList(aliceVideo, bob),
                ids(store.list(null, GalleryItem.VIDEO, false, null, GalleryStore.SORT_NEWEST)));
        // The underscore is matched as itself, not as any one character.
        assertEquals(Collections.singletonList(alice),
                ids(store.list(null, null, false, "ALICE_", GalleryStore.SORT_NEWEST)));
        assertEquals(Collections.singletonList(bob),
                ids(store.list(null, null, false, "ob", GalleryStore.SORT_NEWEST)));
    }

    @Test
    public void usernameSortReadsAnIndexInOrder() {
        assertEquals("idx_gallery_owner", sortIndex(null));
        assertEquals("idx_gallery_tab_owner", sortIndex("reels"));
    }

    /** The one index the username-sorted query reads, failing when it also sorts in a temporary tree. */
    private String sortIndex(String source) {
        List<String> args = new ArrayList<>();
        String query = GalleryStore.listQuery(source, null, false, null, GalleryStore.SORT_USERNAME, false, null,
                Collections.emptySet(), args);
        StringBuilder plan = new StringBuilder();
        try (Cursor rows = db.rawQuery("EXPLAIN QUERY PLAN " + query, args.toArray(new String[0]))) {
            while (rows.moveToNext()) plan.append(rows.getString(rows.getColumnCount() - 1)).append('\n');
        }
        assertFalse(plan.toString(), plan.indexOf("TEMP B-TREE") >= 0);
        if (plan.indexOf("idx_gallery_tab_owner") >= 0) return "idx_gallery_tab_owner";
        return plan.indexOf("idx_gallery_owner") >= 0 ? "idx_gallery_owner" : plan.toString();
    }

    @Test
    public void favoritesAreListedAndGoWithTheirDownload() throws Exception {
        long first = saved(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "1");
        long second = saved(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "2");
        store.setFavorite(false, first, true);
        store.setFavorite(false, first, true);
        store.setFavorite(true, first, true);

        List<GalleryStore.Entry> starred = store.list(null, null, true, null, GalleryStore.SORT_NEWEST);
        assertEquals(Collections.singletonList(first), ids(starred));
        assertTrue(starred.get(0).favorite);
        assertFalse(store.list(GalleryTab.POSTS).get(0).favorite);
        assertEquals(Collections.singleton(first), store.favoriteVaultIds());

        assertTrue(store.delete(first));
        assertTrue(store.list(null, null, true, null, GalleryStore.SORT_NEWEST).isEmpty());
        // The DM item's star is its own row, untouched by the download's delete.
        assertEquals(Collections.singleton(first), store.favoriteVaultIds());
        store.setFavorite(true, first, false);
        assertTrue(store.favoriteVaultIds().isEmpty());
        assertEquals(Collections.singletonList(second), ids(store.list(GalleryTab.POSTS)));
    }

    @Test
    public void hasTellsWhetherASourceHasDownloads() throws Exception {
        assertFalse(store.has("dms"));
        saved(GalleryTab.DMS, GalleryItem.PHOTO, "alice", "1");
        assertTrue(store.has("dms"));
        assertFalse(store.has("reels"));
        assertFalse(store.has(GalleryStore.SOURCE_UNKNOWN));
    }

    @Test
    public void aGenericUrlDownloadHasAnUnknownSourceNotPosts() throws Exception {
        long post = saved(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "1");
        // As a profile picture saves: Posts by fallback, with neither a link nor a media id.
        GalleryItem picture = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "bob", null, null, null, null, null);
        long unknown = store.publish(part("2"), picture, "bob", "bob.jpg", GalleryStore.Conflict.RENAME);

        assertEquals(Collections.singletonList(post),
                ids(store.list("posts", null, false, null, GalleryStore.SORT_NEWEST)));
        List<GalleryStore.Entry> unproven = store.list(GalleryStore.SOURCE_UNKNOWN, null, false, null,
                GalleryStore.SORT_NEWEST);
        assertEquals(Collections.singletonList(unknown), ids(unproven));
        assertEquals(GalleryStore.SOURCE_UNKNOWN, unproven.get(0).source);
        assertEquals(Arrays.asList(unknown, post), ids(store.list(null, null, false, null, GalleryStore.SORT_NEWEST)));
        assertTrue(store.has(GalleryStore.SOURCE_UNKNOWN));
        assertEquals("posts", GalleryStore.source("posts", "https://www.instagram.com/p/a/", null));
        assertEquals("posts", GalleryStore.source("posts", "", "22"));
        assertEquals(GalleryStore.SOURCE_UNKNOWN, GalleryStore.source("posts", "", null));
        assertEquals("dms", GalleryStore.source("dms", null, null));
    }

    @Test
    public void thisAccountOnlyKeepsTheCurrentAccountsDownloads() throws Exception {
        Set<String> none = Collections.emptySet();
        long mine = savedBy("33", GalleryTab.POSTS, "1");
        long other = savedBy("44", GalleryTab.POSTS, "2");
        long unknown = savedBy(null, GalleryTab.REELS, "3");

        assertEquals(Arrays.asList(unknown, other, mine),
                ids(store.list(null, null, false, null, GalleryStore.SORT_NEWEST, false, "33", none)));
        assertEquals(Collections.singletonList(mine),
                ids(store.list(null, null, false, null, GalleryStore.SORT_NEWEST, true, "33", none)));
        assertEquals(Collections.singletonList(other),
                ids(store.list("posts", null, false, "ALI", GalleryStore.SORT_USERNAME, true, "44", none)));
        assertTrue(store.list("reels", null, false, null, GalleryStore.SORT_NEWEST, true, "33", none).isEmpty());
        // An unknown current account matches nothing, not every download.
        assertTrue(store.list(null, null, false, null, GalleryStore.SORT_NEWEST, true, null, none).isEmpty());

        List<String> args = new ArrayList<>();
        GalleryStore.listQuery("posts", GalleryItem.PHOTO, false, "a", GalleryStore.SORT_NEWEST, true, "33", none,
                args);
        assertEquals(Arrays.asList("posts", "33", GalleryItem.PHOTO, "%a%"), args);
    }

    @Test
    public void hiddenSourcesLeaveAllButKeepTheirOwnTabs() throws Exception {
        long post = savedBy("33", GalleryTab.POSTS, "1");
        long reel = savedBy("44", GalleryTab.REELS, "2");
        clock[0] += 60_000;
        GalleryItem picture = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "bob", null, null, null, "33", null);
        long unknown = store.publish(part("3"), picture, null, "bob.jpg", GalleryStore.Conflict.RENAME);
        long imported = savedBy(null, GalleryTab.IMPORTED, "4");

        Set<String> postsAndImported = new LinkedHashSet<>(Arrays.asList("posts", "imported"));
        assertEquals(Arrays.asList(unknown, reel), ids(all(false, postsAndImported)));
        assertEquals(Arrays.asList(imported, reel, post),
                ids(all(false, Collections.singleton(GalleryStore.SOURCE_UNKNOWN))));
        assertEquals(Arrays.asList(unknown, post), ids(all(true, Collections.singleton("reels"))));
        // A hidden source's own tab still lists it.
        assertEquals(Collections.singletonList(post), ids(store.list("posts", null, false, null,
                GalleryStore.SORT_NEWEST, false, null, postsAndImported)));
        assertEquals(Collections.singletonList(imported), ids(store.list("imported", null, false, null,
                GalleryStore.SORT_NEWEST, false, null, postsAndImported)));

        List<String> args = new ArrayList<>();
        GalleryStore.listQuery(null, GalleryItem.VIDEO, false, null, GalleryStore.SORT_NEWEST, true, "33",
                postsAndImported, args);
        assertEquals(Arrays.asList("posts", "imported", "33", GalleryItem.VIDEO), args);
    }

    /** All, newest first, without {@code hidden}; with {@code accountOnly} only what account 33 saved. */
    private List<GalleryStore.Entry> all(boolean accountOnly, Set<String> hidden) {
        return store.list(null, null, false, null, GalleryStore.SORT_NEWEST, accountOnly, "33", hidden);
    }

    /** A photo of alice with a link, saved by {@code accountId} one minute after the previous download. */
    private long savedBy(String accountId, GalleryTab tab, String content) throws IOException {
        clock[0] += 60_000;
        GalleryItem item = new GalleryItem(tab, GalleryItem.PHOTO, "alice", null, "m" + content,
                "https://www.instagram.com/p/" + content + "/", accountId, null);
        return store.publish(part(content), item, null, "f.jpg", GalleryStore.Conflict.RENAME);
    }

    /** A download with a media id one minute after the previous one, as big as {@code content}. */
    private long saved(GalleryTab tab, String kind, String owner, String content) throws IOException {
        clock[0] += 60_000;
        GalleryItem item = new GalleryItem(tab, kind, owner, null, "m" + content, null, null, null);
        String name = GalleryItem.VIDEO.equals(kind) ? "f.mp4" : "f.jpg";
        return store.publish(part(content), item, null, name, GalleryStore.Conflict.RENAME);
    }

    private static GalleryItem story(String mediaId) {
        return new GalleryItem(GalleryTab.STORIES, GalleryItem.PHOTO, "alice", "11", mediaId, null, "33", 5000L);
    }

    private File thumb(File file) {
        return new File(thumbs, file.getName() + ".jpg");
    }

    private File part(String content) throws IOException {
        File part = store.partFile();
        write(part, content);
        return part;
    }

    private long publish(String subFolder, String fileName, boolean overwrite) throws IOException {
        return store.publish(part("content"), POST, subFolder, fileName,
                overwrite ? GalleryStore.Conflict.OVERWRITE : GalleryStore.Conflict.RENAME);
    }

    private File file(long id) {
        for (GalleryStore.Entry entry : store.list(GalleryTab.POSTS)) {
            if (entry.id == id) return entry.file;
        }
        throw new AssertionError("No item " + id);
    }

    private long rows() {
        return DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM gallery_items", null);
    }

    private static long[] row(long id, long savedAt, long size) {
        return new long[]{id, savedAt, size};
    }

    private static List<Long> ids(List<GalleryStore.Entry> entries) {
        List<Long> out = new ArrayList<>();
        for (GalleryStore.Entry entry : entries) out.add(entry.id);
        return out;
    }

    private static void write(File file, String content) throws IOException {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
