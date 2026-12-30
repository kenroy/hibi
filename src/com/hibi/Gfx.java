package com.hibi;

/** Drawing surface in design units (952 x 1271). Implemented for Android and for the desktop preview. */
public interface Gfx {
    int BOLD = 1, ITALIC = 2, SERIF = 4, SPACED = 8;
    int LEFT = 0, CENTER = 1, RIGHT = 2;

    void fill(float x, float y, float w, float h, float radius, int gray);
    void stroke(float x, float y, float w, float h, float radius, int gray, float width);
    void line(float x1, float y1, float x2, float y2, int gray, float width);
    void disc(float cx, float cy, float r, int gray);
    void ring(float cx, float cy, float r, int gray, float width);
    /** Angles in degrees, clockwise from 3 o'clock. */
    void arc(float cx, float cy, float r, float start, float sweep, boolean filled, int gray, float width);
    void text(String s, float x, float baseline, float size, int gray, int style, int align);
    float textWidth(String s, float size, int style);
}
