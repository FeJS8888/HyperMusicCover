package com.os4.musiccover.cover;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkQualityTest {
    @Test public void upgradeOnlyWhenItAddsUsablePixelsAtTheSameAspect() {
        assertTrue(ArtworkQuality.undersized(360, 1220));
        assertFalse(ArtworkQuality.undersized(1200, 1220));
        assertTrue(ArtworkQuality.improves(360,360,1200,1200));
        assertFalse(ArtworkQuality.improves(360,360,400,400));
        assertFalse(ArtworkQuality.improves(360,360,1200,960));
    }
    @Test public void acceptsCompressionNoiseButRejectsRearrangedCoverWithSamePalette() {
        int[] a = new int[576], b = new int[576];
        Arrays.fill(a, 0, 288, 0xff333366); Arrays.fill(a, 288, 576, 0xff884422);
        Arrays.fill(b, 0, 288, 0xff353568); Arrays.fill(b, 288, 576, 0xff864323);
        assertTrue(ArtworkQuality.matches(a,b));
        Arrays.fill(b, 0, 288, a[500]); Arrays.fill(b, 288, 576, a[0]);
        assertFalse(ArtworkQuality.matches(a,b));
    }
    @Test public void rejectsDifferentArtworkOnMostlyIdenticalBackground() {
        int[] a = new int[576], b = new int[576];
        Arrays.fill(a, 0xffbbbbbb); Arrays.fill(b, 0xffbbbbbb);
        Arrays.fill(b, 0, 38, 0xff663366);
        assertFalse(ArtworkQuality.matches(a,b));
    }
}
