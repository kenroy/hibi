package com.hibi;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

final class AndroidGfx implements Gfx {
    private final Canvas c;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF r = new RectF();

    AndroidGfx(Canvas c) { this.c = c; }

    private Paint paint(int gray, Paint.Style style, float width) {
        p.setColor(Color.rgb(gray, gray, gray));
        p.setStyle(style);
        p.setStrokeWidth(width);
        return p;
    }

    public void fill(float x, float y, float w, float h, float rad, int gray) {
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, rad, rad, paint(gray, Paint.Style.FILL, 0));
    }
    public void stroke(float x, float y, float w, float h, float rad, int gray, float width) {
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, rad, rad, paint(gray, Paint.Style.STROKE, width));
    }
    public void line(float x1, float y1, float x2, float y2, int gray, float width) {
        c.drawLine(x1, y1, x2, y2, paint(gray, Paint.Style.STROKE, width));
    }
    public void disc(float cx, float cy, float rad, int gray) { c.drawCircle(cx, cy, rad, paint(gray, Paint.Style.FILL, 0)); }
    public void ring(float cx, float cy, float rad, int gray, float width) { c.drawCircle(cx, cy, rad, paint(gray, Paint.Style.STROKE, width)); }
    public void arc(float cx, float cy, float rad, float start, float sweep, boolean filled, int gray, float width) {
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(r, start, sweep, false, paint(gray, filled ? Paint.Style.FILL : Paint.Style.STROKE, width));
    }

    private void font(float size, int style) {
        int s = ((style & BOLD) != 0 ? Typeface.BOLD : 0) | ((style & ITALIC) != 0 ? Typeface.ITALIC : 0);
        p.setTypeface(Typeface.create((style & SERIF) != 0 ? Typeface.SERIF : Typeface.SANS_SERIF, s));
        p.setTextSize(size);
        p.setLetterSpacing((style & SPACED) != 0 ? 0.06f : 0f);
    }
    public float textWidth(String s, float size, int style) { font(size, style); return p.measureText(s); }
    public void text(String s, float x, float y, float size, int gray, int style, int align) {
        float w = textWidth(s, size, style);
        paint(gray, Paint.Style.FILL, 0);
        c.drawText(s, align == CENTER ? x - w / 2 : align == RIGHT ? x - w : x, y, p);
    }
}
