package com.os4.musiccover.clock;

import org.junit.Test;
import static org.junit.Assert.*;

public class InkRampTest {
    @Test public void repeatedPaletteWritesDoNotPostponeTheEndpoint() {
        InkRamp r = new InkRamp();
        r.snap(0xff002060);
        r.aim(0xffe09010, 100, 470);
        int middle = r.sample(240);
        assertNotEquals(r.from, middle);
        assertNotEquals(r.to, middle);
        r.aim(r.to, 240, 610);
        assertEquals(470, r.end);
        assertEquals(0xffe09010, r.sample(470));
    }
    @Test public void rapidTrackChangeAndExitContinueFromThePaintedFrame() {
        InkRamp r = new InkRamp();
        int wallpaper = 0xddeeeeee;
        r.snap(wallpaper);
        r.aim(0xffcc1100, 10, 380);
        int red = r.sample(60);
        r.aim(0xff2244bb, 75, 255);
        assertEquals(red, r.sample(75));
        int blue = r.sample(130);
        assertNotEquals(red, blue);
        r.aim(wallpaper, 140, 510);
        assertEquals(blue, r.sample(140));
        assertEquals(wallpaper, r.sample(510));
    }
}
