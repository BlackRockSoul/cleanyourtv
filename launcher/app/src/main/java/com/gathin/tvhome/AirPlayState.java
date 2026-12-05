package com.gathin.tvhome;

/** Small, version-independent vocabulary shared with the receiver. Unknown values fail closed. */
enum AirPlayState {
    OFF, READY, CONNECTED, STARTING, ERROR;

    static AirPlayState fromWire(String value) {
        if (value == null) return null;
        switch (value) {
            case "off": return OFF;
            case "ready": return READY;
            case "connected": return CONNECTED;
            case "starting": return STARTING;
            case "error": return ERROR;
            default: return null;
        }
    }

    boolean canToggle() {
        return this != STARTING;
    }

    boolean enableOnToggle() {
        return this == OFF || this == ERROR;
    }
}
