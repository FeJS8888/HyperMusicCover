package com.os4.musiccover.cover;

/** Package check for media sessions whose artwork must stay on the system media card. */
public final class BilibiliMediaPolicy {
    private BilibiliMediaPolicy() {}

    public static boolean isBilibili(String packageName) {
        return "tv.danmaku.bili".equals(packageName)
                || "com.bilibili.app.in".equals(packageName)
                || "com.bilibili.app.blue".equals(packageName);
    }
}
