package com.os4.musiccover.cover;

import org.junit.Test;

import static org.junit.Assert.*;

public class BilibiliMediaPolicyTest {
    @Test public void recognizesBilibiliPlayerPackages() {
        assertTrue(BilibiliMediaPolicy.isBilibili("tv.danmaku.bili"));
        assertTrue(BilibiliMediaPolicy.isBilibili("com.bilibili.app.in"));
        assertTrue(BilibiliMediaPolicy.isBilibili("com.bilibili.app.blue"));
    }

    @Test public void leavesOtherMediaPlayersUntouched() {
        assertFalse(BilibiliMediaPolicy.isBilibili("com.netease.cloudmusic"));
        assertFalse(BilibiliMediaPolicy.isBilibili(null));
    }
}
