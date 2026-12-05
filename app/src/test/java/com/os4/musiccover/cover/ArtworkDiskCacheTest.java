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
}
