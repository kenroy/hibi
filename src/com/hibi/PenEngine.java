package com.hibi;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.util.Log;
import android.view.View;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;

/**
 * Bridge to the Supernote firmware's native pen-writing engine (android.view.EinkPWInterface),
 * reached through the hidden View.getPWInterFace(). The firmware draws the live ink itself, off the
 * UI thread, which is what makes Supernote's own apps feel instant.
 *
 * Technique adapted from AnimInk (MIT) by YoramDevGH, https://github.com/YoramDevGH/AnimInk
 * (SupernotePenEngine.java), and cross-checked against mpdairy/monopaint (MIT).
 */
final class PenEngine {
    static final String TAG = "HibiPen";

    interface Listener {
        /** px: copied ARGB pixels of the dirty rect; bw/bh: size of the firmware bitmap. UI thread. */
        void onStrokeFinished(int[] px, Rect rect, int bw, int bh);
    }

    private final View host;
    private final Object ctl;
    @SuppressWarnings("FieldCanBeLocal")
    private final Object proxy;
    private int defaultObjectType = 0;

    static PenEngine create(View host, Listener l) {
        try { return new PenEngine(host, l); }
        catch (Throwable t) { Log.w(TAG, "native pen unavailable: " + t); return null; }
    }

    private PenEngine(final View host, final Listener l) throws ReflectiveOperationException {
        this.host = host;
        Method getter = View.class.getMethod("getPWInterFace");
        ctl = getter.invoke(host);
        if (ctl == null) throw new IllegalStateException("PW interface is null");
        Class<?> cb = Class.forName("android.view.EinkPWInterface$PWDrawEventWithPoint");
        proxy = Proxy.newProxyInstance(host.getClass().getClassLoader(), new Class<?>[]{cb},
                new java.lang.reflect.InvocationHandler() {
                    public Object invoke(Object p, Method m, Object[] a) {
                        if ("onTouchDrawEnd".equals(m.getName()) && a != null && a.length >= 2
                                && a[0] instanceof Bitmap && a[1] instanceof Rect) {
                            try {
                                Bitmap b = (Bitmap) a[0];
                                final Rect r = new Rect((Rect) a[1]);
                                final int bw = b.getWidth(), bh = b.getHeight();
                                if (!r.intersect(0, 0, bw, bh)) return null;
                                final int[] px = new int[r.width() * r.height()];
                                b.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height()); // copy now: firmware-owned
                                host.post(new Runnable() { public void run() { l.onStrokeFinished(px, r, bw, bh); } });
                            } catch (Throwable t) { Log.w(TAG, "stroke copy failed: " + t); }
                        }
                        return null;
                    }
                });
        try { Object d = call("getDrawObjectType"); if (d instanceof Integer) defaultObjectType = (Integer) d; } catch (Throwable ignored) { }
        call("setDrawEventListener", new Class<?>[]{cb}, proxy);
        call("setDrawObjectPaintAntiAlias", new Class<?>[]{int.class}, 0);
        call("setOneWordDelayMs", new Class<?>[]{int.class}, 0);
        call("setPenColor", new Class<?>[]{int.class}, Color.BLACK);
        call("disablePenErase", new Class<?>[]{boolean.class}, false);
        try { call("setFingerWritable", new Class<?>[]{boolean.class}, false); } catch (Throwable ignored) { }
        // Keep touch events flowing to the host view (finger taps still navigate).
        call("enableTouchDispatch", new Class<?>[]{int.class}, 1);
        setPen(2, 10f, Color.BLACK);
        call("setPWEnabled", new Class<?>[]{boolean.class}, true);
    }

    /** Select a native pen: raw engine pen type, base width in px, gray level. Fully leaves eraser mode first. */
    void setPen(int type, float width, int color) {
        try {
            try { call("setUserErase", new Class<?>[]{boolean.class}, false); } catch (Throwable ignored) { }
            call("setDrawObjectType", new Class<?>[]{int.class}, defaultObjectType);
            // Bounce through another pen type so the engine rebuilds its pen object even if the type is unchanged.
            call("setPenType", new Class<?>[]{int.class}, type == 2 ? 4 : 2);
            call("setPenType", new Class<?>[]{int.class}, type);
            call("setPenStdWidth", new Class<?>[]{float.class}, width);
            call("setPenColor", new Class<?>[]{int.class}, color);
            try { call("disablePenErase", new Class<?>[]{boolean.class}, false); } catch (Throwable ignored) { }
            Object ot = call("getDrawObjectType");
            if (ot instanceof Integer && (Integer) ot == 5) call("setDrawObjectType", new Class<?>[]{int.class}, defaultObjectType);
        } catch (Throwable t) { Log.w(TAG, "setPen: " + t); }
    }

    void setEraser() {
        try {
            call("setPenStdEraseWidth", new Class<?>[]{float.class}, 42f);
            call("setDrawObjectType", new Class<?>[]{int.class}, 5);
        } catch (Throwable t) { Log.w(TAG, "setEraser: " + t); }
    }

    void setEnabled(boolean on) {
        try { call("setPWEnabled", new Class<?>[]{boolean.class}, on); } catch (Throwable ignored) { }
    }

    /** Pen only writes inside these rects; everything else (toolbar, footer buttons) stays a normal touch target. */
    void setWritableRects(java.util.List<Rect> rects) {
        try {
            call("rmAllWritableRects");
            java.util.ArrayList<Rect> copy = new java.util.ArrayList<>();
            for (Rect r : rects) copy.add(new Rect(r));
            call("addWritableRects", new Class<?>[]{java.util.List.class}, copy);
        } catch (Throwable t) { Log.w(TAG, "writable rects: " + t); }
    }

    /** Replace everything the firmware is holding with this page's ink (null/blank = empty page). */
    void load(Bitmap page) {
        try {
            call("clearContent", new Class<?>[]{Rect.class, boolean.class, boolean.class}, null, true, true);
            if (page != null)
                call("setPWBitmap", new Class<?>[]{Bitmap.class, Rect.class, Rect.class, boolean.class}, page, null, null, true);
            call("invalidateHost", new Class<?>[]{Rect.class}, (Object) null);
        } catch (Throwable t) { Log.w(TAG, "load: " + t); }
    }

    /** Hand a stylus MotionEvent to the firmware engine (needed for sideloaded apps on this firmware). */
    void forward(android.view.MotionEvent ev) {
        try { call("sendBackEvent", new Class<?>[]{android.view.MotionEvent.class, boolean.class}, ev, false); }
        catch (Throwable t) { Log.w(TAG, "forward: " + t); }
    }

    boolean isWriting() {
        try { return Boolean.TRUE.equals(call("isCurrentWriting")); } catch (Throwable t) { return false; }
    }

    /** The firmware's drawing surface exists once its backing bitmap is available. */
    boolean isReady() {
        try { return call("getPureWriteBitmap") != null; } catch (Throwable t) { return false; }
    }

    void setBitmapVisible(boolean v) {
        try { call("setPWBitmapInVisible", new Class<?>[]{boolean.class}, !v); } catch (Throwable ignored) { }
    }

    void close() {
        try {
            Class<?> cb = Class.forName("android.view.EinkPWInterface$PWDrawEventWithPoint");
            call("setDrawEventListener", new Class<?>[]{cb}, (Object) null);
        } catch (Throwable ignored) { }
    }

    private Object call(String name, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        try {
            return ctl.getClass().getMethod(name, types).invoke(ctl, args);
        } catch (InvocationTargetException e) {
            Throwable c = e.getCause();
            if (c instanceof ReflectiveOperationException) throw (ReflectiveOperationException) c;
            throw e;
        }
    }

    private Object call(String name) throws ReflectiveOperationException { return call(name, new Class<?>[0]); }
}
