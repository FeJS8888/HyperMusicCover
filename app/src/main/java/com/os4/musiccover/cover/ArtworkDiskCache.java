package com.os4.musiccover.cover;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;

/** Private to the serial HD artwork worker. Only complete, verified images are published. */
final class ArtworkDiskCache {
    private final File directory;
    private final long limit;
    private final boolean keepSongs;
    private static final java.util.Set<File> swept = new java.util.HashSet<>();

    static ArtworkDiskCache songArchive(File directory) {
        // A per-file sanity limit, never an aggregate eviction policy for the song library.
        return songArchive(directory, 16L * 1024 * 1024);
    }
    static ArtworkDiskCache songArchive(File directory, long maxFileBytes) {
        return new ArtworkDiskCache(directory,maxFileBytes,true);
    }

    ArtworkDiskCache(File directory) { this(directory, 48L * 1024 * 1024); }
    ArtworkDiskCache(File directory, long limit) {
        this(directory, limit, false);
    }
    private ArtworkDiskCache(File directory, long limit, boolean keepSongs) {
        this.keepSongs = keepSongs;
        this.directory = directory;
        this.limit = limit;
    }

    private File entry(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(68);
            for (byte b : hash) {
                name.append(Character.forDigit((b & 255) >> 4, 16));
                name.append(Character.forDigit(b & 15, 16));
            }
            return new File(directory, name.append(".png").toString());
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    File find(String key) {
        File f = entry(key);
        if (!f.isFile()) return null;
        if (f.length() > 0 && f.length() <= limit) return f;
        f.delete();
        return null;
    }

    interface Encoder { boolean encode(OutputStream out) throws IOException; }

    void write(String key, Encoder encoder) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory())
            throw new IOException("Cannot create artwork cache");
        // A hot reload can briefly leave the old generation finishing its encode.
        boolean sweep;
        synchronized (swept) { sweep = swept.add(directory); }
        if (sweep) cleanOldPartials();
        File tmp = File.createTempFile("pending", ".tmp", directory);
        try {
            try (OutputStream out = new FileOutputStream(tmp)) {
                if (!encoder.encode(out)) throw new IOException("Cannot encode artwork");
            }
            if (tmp.length() == 0 || tmp.length() > limit) throw new IOException("Invalid cache entry size");
            Files.move(tmp.toPath(), entry(key).toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } finally { tmp.delete(); }
        if (keepSongs) return;
        File[] images = directory.listFiles((dir, name) -> name.endsWith(".png"));
        if (images == null) return;
        long total = 0;
        for (File image : images) total += image.length();
        if (total <= limit) return;
        Arrays.sort(images, Comparator.comparingLong(File::lastModified));
        for (File image : images) {
            long bytes = image.length();
            if (image.delete()) total -= bytes;
            if (total <= limit) break;
        }
    }
    private void cleanOldPartials() {
        File[] partials = directory.listFiles((dir, name) -> name.endsWith(".tmp"));
        long stale = System.currentTimeMillis() - 3_600_000L;
        if (partials != null) for (File file : partials) if (file.lastModified() < stale) file.delete();
    }

}
