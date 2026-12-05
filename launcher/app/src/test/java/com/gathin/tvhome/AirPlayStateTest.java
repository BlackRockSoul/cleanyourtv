package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.*;

public class AirPlayStateTest {
    @Test public void decodesOnlyKnownStates() {
        assertEquals(AirPlayState.OFF, AirPlayState.fromWire("off"));
        assertEquals(AirPlayState.READY, AirPlayState.fromWire("ready"));
        assertEquals(AirPlayState.CONNECTED, AirPlayState.fromWire("connected"));
        assertEquals(AirPlayState.STARTING, AirPlayState.fromWire("starting"));
        assertEquals(AirPlayState.ERROR, AirPlayState.fromWire("error"));
        assertNull(AirPlayState.fromWire(null));
        assertNull(AirPlayState.fromWire("unexpected"));
    }

    @Test public void enablesWhenOffOrRetryingAndDisablesWhenOn() {
        assertTrue(AirPlayState.OFF.enableOnToggle());
        assertTrue(AirPlayState.ERROR.enableOnToggle());
        assertFalse(AirPlayState.READY.enableOnToggle());
        assertFalse(AirPlayState.CONNECTED.enableOnToggle());
        assertFalse(AirPlayState.STARTING.canToggle());
    }
}
