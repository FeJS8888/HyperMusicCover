package com.os4.musiccover.cover;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.SystemClock;
import com.os4.musiccover.Gen;
import com.os4.musiccover.Http;
import com.os4.musiccover.Main;
import com.os4.musiccover.Xp;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;

/** Resolves a better copy off the cover worker. At most one running and one pending lookup. */
final class HdArtwork {
    private static final String TAG = "MCHdArt";
    private static final int GRID = 24;
    static final class Source {
        final String pkg, uri, title, artist, album, id;
        final String song;
        boolean restored;
        Source(String pkg, MediaMetadata md) {
            this.pkg = pkg;
            uri = AlbumArt.artworkUri(md);
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            id = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            song = SongArtworkKey.of(pkg,id,title,artist,album,md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        }
        boolean kugou() {
            return ("com.kugou.android.lite".equals(pkg) || "com.kugou.android".equals(pkg))
                    && id != null && id.matches("[0-9]{1,18}") && title != null;
        }
        String cacheKey() { return pkg + "|" + (album != null && !album.isEmpty() ? album : uri != null ? uri : id); }
    }
    private static final LinkedHashMap<String, Bitmap> cache = new LinkedHashMap<>(4, .75f, true);
    private static final LinkedHashMap<String, Long> missed = new LinkedHashMap<>();
    private static Runnable pending;
    private static boolean running;

    static int[] grid(Bitmap image) {
        // Average samples over the same normalized cells at both resolutions. Scaling twice
        // through Android's bitmap filter can select different fine edges in the same artwork.
        Bitmap src = image.getConfig() == Bitmap.Config.HARDWARE
                ? image.copy(Bitmap.Config.ARGB_8888, false) : image;
        if (src == null) return null;
        try {
            int w = src.getWidth(), h = src.getHeight();
            int[] row = new int[w], grid = new int[GRID * GRID];
            final int side = 8, samples = GRID * side;
            int[] xs = new int[samples];
            for (int x = 0; x < samples; x++) xs[x] = (int)((2L*x+1)*w/(2L*samples));
            int[] sums = new int[4 * GRID];
            for (int gy = 0; gy < GRID; gy++) {
                java.util.Arrays.fill(sums, 0);
                for (int sy = 0; sy < side; sy++) {
                    int y = (int)((2L*(gy*side+sy)+1)*h/(2L*samples));
                    src.getPixels(row, 0, w, 0, y, w, 1);
                    for (int x = 0; x < samples; x++) {
                        int color = row[xs[x]], offset = 4 * (x/side);
                        for (int ch = 0; ch < 4; ch++) sums[offset+ch] += (color >>> (ch*8)) & 255;
                    }
                }
                for (int gx = 0; gx < GRID; gx++) {
                    int color = 0;
                    for (int ch = 0; ch < 4; ch++) color |= (sums[4*gx+ch]/(side*side)) << (ch*8);
                    grid[gy*GRID+gx] = color;
                }
            }
            return grid;
        } finally { if (src != image) src.recycle(); }
    }

    private static synchronized Bitmap memory(String song) { return cache.get(song); }
    private static synchronized void remember(String song, Bitmap image) {
        if (song == null) return;
        cache.put(song, image);
        while (cache.size() > 2) cache.remove(cache.keySet().iterator().next());
    }
    private static ArtworkDiskCache archive(Context ctx) {
        return ArtworkDiskCache.songArchive(new File(ctx.getNoBackupFilesDir(), "mc-song-art-v1"));
    }
    // Workers only. A confirmed song can restore its image even without a thumbnail or URI.
    static Bitmap saved(Context ctx, String song) {
        if (song == null) return null;
        Bitmap hit = memory(song);
        if (hit != null) return hit;
        try {
            File file = archive(ctx).find(song);
            if (file == null) return null;
            hit = decode(file);
            if (hit != null) {
                remember(song,hit);
                Xp.log(TAG + " restored saved song cover " + hit.getWidth() + "x" + hit.getHeight());
            }
            return hit;
        } catch (RuntimeException | OutOfMemoryError e) { Xp.w(TAG + " archive read: " + e); return null; }
    }
    static Bitmap firstCover(Context ctx, Source s, Bitmap session) {
        if (s.song == null || BilibiliMediaPolicy.isBilibili(s.pkg)) return null;
        Bitmap hit = saved(ctx,s.song);
        if (hit != null) {
            if (session != null && Math.max(hit.getWidth(),hit.getHeight()) < 1600
                    && session.getWidth() > hit.getWidth() && session.getHeight() > hit.getHeight()) return null;
            s.restored = true;
            return hit;
        }
        // v1 was keyed by album. Only promote it after the current song's thumbnail agrees.
        if (session == null || !ArtworkQuality.undersized(session.getWidth(),Main.sScreenW)) return null;
        try {
            File old = new ArtworkDiskCache(new File(ctx.getCacheDir(), "mc-hd-art-v1")).find(s.cacheKey());
            if (old == null) return null;
            Bitmap decoded = decode(old);
            if (decoded == null) return null;
            int[] thumb = grid(session);
            if (thumb == null || validate(decoded,session.getWidth(),session.getHeight(),thumb,s) == null) {
                decoded.recycle(); return null;
            }
            archive(ctx).write(s.song, out -> { java.nio.file.Files.copy(old.toPath(),out); return true; });
            remember(s.song,decoded);
            s.restored = true;
            Xp.log(TAG + " migrated verified song cover for " + s.id);
            return decoded;
        } catch (IOException | RuntimeException | OutOfMemoryError e) { Xp.w(TAG + " migration: " + e); return null; }
    }
    static void save(Context ctx, Source s, Bitmap image) {
        if (s.song == null || BilibiliMediaPolicy.isBilibili(s.pkg)) return;
        try {
            int side = Math.max(image.getWidth(),image.getHeight());
            Bitmap sized = side <= 1600 ? image : Bitmap.createScaledBitmap(image,
                    Math.max(1,(int)(1600L*image.getWidth()/side)), Math.max(1,(int)(1600L*image.getHeight()/side)),true);
            Bitmap store = sized.getConfig() == Bitmap.Config.HARDWARE ? sized.copy(Bitmap.Config.ARGB_8888,false) : sized;
            if (store == null) return;
            archive(ctx).write(s.song, out -> store.compress(Bitmap.CompressFormat.PNG,100,out));
            remember(s.song,store);
            Xp.log(TAG + " saved song cover for " + s.id);
        } catch (IOException | RuntimeException | OutOfMemoryError e) { Xp.w(TAG + " archive write: " + e); }
    }
    private static boolean active(int gen, String track) {
        return Gen.live() && gen == Main.sPushGen && Main.sCoverMode && track.equals(Main.sTrackKey);
    }
    interface Ready { void accept(Bitmap image); }
    static synchronized void request(Context ctx, Source s, int w, int h, int[] thumb,
                                    int gen, String track, Ready ready) {
        String key = s.cacheKey() + '|' + s.id + '|' + s.uri + '|' + java.util.Arrays.hashCode(thumb);
        pending = () -> {
            if (!active(gen,track)) return;
            Bitmap image = memory(s.song);
            boolean fetched = false;
            if (image == null) {
                synchronized (HdArtwork.class) {
                    Long retry = missed.get(key);
                    if (retry != null && SystemClock.uptimeMillis() < retry) return;
                }
                image = validate(read(ctx,s.uri),w,h,thumb,s);
                if (image == null && s.kugou() && active(gen,track))
                    image = validate(read(ctx,kugouUrl(s)),w,h,thumb,s);
                fetched = image != null;
            }
            if (image != null) {
                if (active(gen,track)) ready.accept(image);
                if (fetched) save(ctx,s,image);
            } else synchronized (HdArtwork.class) {
                if (!active(gen,track)) return;
                missed.put(key, SystemClock.uptimeMillis() + 60_000);
                if (missed.size() > 12) missed.remove(missed.keySet().iterator().next());
            }
        };
        if (running) return;
        running = true;
        Gen.thread("mc-hd-art", () -> {
            for (;;) {
                Runnable task;
                synchronized (HdArtwork.class) {
                    task = pending; pending = null;
                    if (task == null) { running = false; return; }
                }
                try { task.run(); } catch (Exception | OutOfMemoryError e) { Xp.w(TAG + ": " + e); }
            }
        });
    }
    private static Bitmap decode(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || Math.max(bounds.outWidth,bounds.outHeight) > 1600) {
            file.delete(); return null;
        }
        Bitmap image = BitmapFactory.decodeFile(file.getPath());
        if (image == null) file.delete();
        return image;
    }
    private static Bitmap validate(Bitmap image, int w, int h, int[] thumb, Source s) {
        if (image == null || !ArtworkQuality.improves(w,h,image.getWidth(),image.getHeight())) return null;
        if (Math.max(image.getWidth(),image.getHeight()) > 1600) {
            double k = 1600. / Math.max(image.getWidth(),image.getHeight());
            image = Bitmap.createScaledBitmap(image, Math.max(1,(int)(image.getWidth()*k)),
                    Math.max(1,(int)(image.getHeight()*k)), true);
            if (!ArtworkQuality.improves(w,h,image.getWidth(),image.getHeight())) return null;
        }
        int[] candidate = grid(image);
        if (candidate == null || !ArtworkQuality.matches(thumb,candidate)) {
            Xp.log(TAG + " rejected different artwork for " + s.id);
            return null;
        }
        Xp.log(TAG + " verified " + image.getWidth() + "x" + image.getHeight() + " for " + s.id);
        return image;
    }
    private static Bitmap read(Context ctx, String raw) {
        if (raw == null) return null;
        try {
            Uri uri = Uri.parse(raw);
            if ("content".equals(uri.getScheme())) {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.getContentResolver(),uri), (d,info,src) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    double k = Math.min(1., 1600. / Math.max(w,h));
                    d.setTargetSize(Math.max(1,(int)(w*k)),Math.max(1,(int)(h*k)));
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            }
            return ArtUri.fetch(raw);
        } catch (Exception e) { return null; }
    }
    private static String kugouUrl(Source s) {
        try {
            String query = Uri.encode(s.title + (s.artist == null ? "" : " " + s.artist));
            Http.Reply songs = Http.get("https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&pagesize=12&showtype=0&keyword=" + query,TAG);
            if (!songs.ok()) return null;
            JSONArray rows = new JSONObject(songs.body).getJSONObject("data").getJSONArray("info");
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                if (!s.id.equals(row.optString("album_audio_id"))) continue;
                String id = row.optString("album_id");
                if (!id.matches("[1-9][0-9]{0,17}")) continue;
                Http.Reply album = Http.get("https://mobileservice.kugou.com/api/v3/album/info?albumid=" + id,TAG);
                if (!album.ok()) return null;
                JSONObject data = new JSONObject(album.body).getJSONObject("data");
                if (!id.equals(data.optString("albumid"))) return null;
                return data.optString("imgurl").replace("{size}","1200");
            }
        } catch (Exception e) { Xp.w(TAG + " catalogue: " + e); }
        return null;
    }
}
