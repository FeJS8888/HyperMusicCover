package com.os4.musiccover.cover;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ArtworkDiskCacheTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void newInstanceReadsPublishedImageAfterFailedReplacement() throws Exception {
        File dir = temp.newFolder();
        ArtworkDiskCache cache = new ArtworkDiskCache(dir, 8);
        String key = "player|../../专辑";
        cache.write(key, out -> { out.write(7); return true; });
        try {
            cache.write(key, out -> { out.write(8); return false; });
            fail("incomplete image published");
        } catch (IOException expected) { }
        File published = new ArtworkDiskCache(dir, 8).find(key);
        assertEquals(dir, published.getParentFile());
        assertArrayEquals(new byte[]{7}, Files.readAllBytes(published.toPath()));
        assertEquals(1, dir.list().length);
    }

    @Test public void evictionKeepsRecentlyUsedArtwork() throws Exception {
        ArtworkDiskCache cache = new ArtworkDiskCache(temp.newFolder(), 6);
        ArtworkDiskCache.Encoder image = out -> { out.write(new byte[3]); return true; };
        cache.write("a", image);
        cache.write("b", image);
        assertTrue(cache.find("b").setLastModified(1000));
        assertTrue(cache.find("a").setLastModified(2000));
        cache.write("c", image);
        assertNull(cache.find("b"));
        assertNotNull(cache.find("a"));
        assertNotNull(cache.find("c"));
    }

    @Test public void truncatedEntryIsRemovedAndCanBeReplaced() throws Exception {
        ArtworkDiskCache cache = new ArtworkDiskCache(temp.newFolder(), 8);
        cache.write("a", out -> { out.write(7); return true; });
        File damaged = cache.find("a");
        Files.write(damaged.toPath(), new byte[0]);
        assertNull(cache.find("a"));
        assertFalse(damaged.exists());
        cache.write("a", out -> { out.write(8); return true; });
        assertNotNull(cache.find("a"));
    }
    @Test public void songArchiveKeepsOlderTracksAcrossReopensEvenOverAggregateLimit() throws Exception {
        File dir = temp.newFolder();
        for (int i = 0; i < 8; i++) {
            int value = i;
            ArtworkDiskCache.songArchive(dir, 3).write("song"+i, out -> {
                out.write(new byte[]{1,2,(byte)value}); return true;
            });
        }
        ArtworkDiskCache reopened = ArtworkDiskCache.songArchive(dir, 3);
        for (int i = 0; i < 8; i++) assertArrayEquals(new byte[]{1,2,(byte)i},
                Files.readAllBytes(reopened.find("song"+i).toPath()));
    }

    @Test public void trackIdsAreScopedToPlayerAndIndependentOfAlbumMetadata() {
        String key = SongArtworkKey.of("a","17","song","artist","collection",123);
        assertEquals(key,SongArtworkKey.of("a","17",null,null,null,0));
        assertNotEquals(key,SongArtworkKey.of("b","17","song","artist","collection",123));
        assertNotEquals(key,SongArtworkKey.of("a","18","song","artist","collection",123));
    }

    @Test public void ambiguousOrMissingSongMetadataNeverAliasesAnAlbum() {
        assertNull(SongArtworkKey.of("a",null,null,null,"collection",0));
        assertNull(SongArtworkKey.of("a",null,"song",null,null,0));
        assertNotEquals(SongArtworkKey.of("a",null,"one|two","three","collection",42),
                SongArtworkKey.of("a",null,"one","two|three","collection",42));
    }

}
