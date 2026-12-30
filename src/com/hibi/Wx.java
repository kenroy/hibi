package com.hibi;

/** One day's weather. */
public final class Wx {
    public static final int SUN = 0, CLOUD = 1, RAIN = 2, SNOW = 3;
    public final int code, hi, lo;
    public final String place;
    public Wx(int code, int hi, int lo, String place) { this.code = code; this.hi = hi; this.lo = lo; this.place = place; }

    /** Which of the four printed icons a WMO weather code belongs to. */
    public int kind() {
        if (code <= 1) return SUN;
        if (code <= 48) return CLOUD;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        return RAIN;
    }

    public String words() {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code <= 48) return "Fog";
        if (code <= 57) return "Drizzle";
        if (code <= 67) return "Rain";
        if (code <= 77) return "Snow";
        if (code <= 82) return "Showers";
        if (code <= 86) return "Snow showers";
        return "Thunderstorms";
    }
}
