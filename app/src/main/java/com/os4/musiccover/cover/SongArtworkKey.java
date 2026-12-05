package com.os4.musiccover.cover;

/** Stable song identity across process restarts. Artwork URLs and album names alone are not song IDs. */
final class SongArtworkKey {
    static String of(String pkg, String id, String title, String artist, String album, long duration) {
        if (blank(pkg)) return null;
        if (!blank(id)) return "id" + part(pkg) + part(id);
        if (blank(title) || (blank(artist) && blank(album) && duration <= 0)) return null;
        return "meta" + part(pkg) + part(title) + part(artist) + part(album) + part(Long.toString(duration));
    }
    private static boolean blank(String v) { return v == null || v.trim().isEmpty(); }
    private static String part(String v) { return v == null ? "-1:" : v.length() + ":" + v; }
}
