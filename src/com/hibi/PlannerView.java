package com.hibi;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows one page at a time. The printed page is drawn by this view; handwriting lives in a bitmap per page,
 * which the Supernote firmware displays and draws into (PenEngine). The pen writes, a finger turns pages.
 */
final class PlannerView extends View implements Pages.Info {
    private final MainActivity act;
    final Weather weather;
    final Backup backup;
    private String page;
    private Pages.Layout layout = new Pages.Layout();
    private float scale = 1;
    private LocalDate today = LocalDate.now();

    private static final int[] STYLE_TYPE = {5, 2, 4, 0, 1, 9};                 // firmware pen types, as in Ink Calendar
    private static final float[] STYLE_SCALE = {1.0f, 1.0f, 0.8f, 0.75f, 1.0f, 2.4f};
    private static final float[] WIDTH_PX = {4f, 7f, 10f, 14f, 20f};

    private final SharedPreferences prefs, moods;
    private PenEngine pen;
    private Bitmap ink;
    private boolean dirty, penErases, forwarding, menu, sunday, toolbar;
    private int tool = Pages.PEN, style, thick, shade;
    private int loadGen;
    private long lastPenMs;
    private float downX, downY, lastX, lastY;
    private int[] softBefore;
    private boolean tracking;

    /** One rectangle of ink before and after a change; a step of undo is a list of them. */
    private static final class Edit {
        final Rect r; final int[] before, after;
        Edit(Rect r, int[] before, int[] after) { this.r = r; this.before = before; this.after = after; }
    }
    private final List<List<Edit>> undos = new ArrayList<>(), redos = new ArrayList<>();

    // Lasso: the loop being drawn, then the ink lifted out of the page until it is put back.
    private Path loop;
    private Bitmap lifted;
    private Edit lift;
    private float dragX, dragY, moveX, moveY;
    private boolean dragging;
    /** Line pens draw black for speed; once the pen rests, the page is reloaded so the chosen gray shows. */
    private final Runnable recolour = new Runnable() { public void run() {
        if (pen != null && (pen.isWriting() || android.os.SystemClock.uptimeMillis() - lastPenMs < 2000)) postDelayed(this, 600);
        else pushInk();
    } };
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    /** Pages queued for saving, so turning straight back never reads a half-written file. */
    private final Map<String, Bitmap> saving = new ConcurrentHashMap<>();
    private final Runnable saver = new Runnable() { public void run() {
        // Wait while the pen is down, and don't set a lifted selection down on its own.
        if (lifted != null || pen != null && pen.isWriting()) postDelayed(this, 1000); else flush();
    } };

    PlannerView(MainActivity act) {
        super(act);
        this.act = act;
        weather = new Weather(act, new Runnable() { public void run() { invalidate(); } });
        backup = new Backup(act, new Runnable() { public void run() { invalidate(); } });
        prefs = act.getSharedPreferences("settings", Context.MODE_PRIVATE);
        style = prefs.getInt("style", 1);
        thick = prefs.getInt("thick", 1);
        shade = prefs.getInt("shade", 0);
        moods = act.getSharedPreferences("mood", Context.MODE_PRIVATE);
        sunday = prefs.getBoolean("sunday", false);
        toolbar = prefs.getBoolean("toolbar", true);
        page = "day:" + Pages.clamp(today);
        renameFirstEditionPages();
    }

    /** Handwriting saved by the first version, when there was only 2027, moves to the 2027 pages. */
    private void renameFirstEditionPages() {
        String[][] moves = {{"plan", "plan:2027"}, {"ahead", "ahead:2028"}, {"habit", "habit:2027"}, {"wellness", "wellness:2027"},
                {"reading", "reading:2027"}, {"watching", "watching:2027"}, {"review", "review:2027"},
                {"my100:1", "my100:2027:1"}, {"my100:2", "my100:2027:2"}, {"my100:3", "my100:2027:3"},
                {"good:1", "good:2027:1"}, {"good:2", "good:2027:2"}};
        for (String[] m : moves) {
            File from = file(m[0]), to = file(m[1]);
            if (from.exists() && !to.exists() && !from.renameTo(to)) Log.w("Hibi", "could not move " + from);
        }
    }

    // ---------- what the pages ask for ----------
    public LocalDate today() { return today; }
    public Wx weather(LocalDate d) { return weather.day(d); }
    public String city() { return weather.city(); }
    public String unit() { return weather.unit(); }
    public java.time.ZoneId zone() { return weather.zone(); }
    public String status() { return weather.status(); }
    public int tool() { return tool; }
    public boolean penMenu() { return menu; }
    public int penStyle() { return style; }
    public int penThick() { return thick; }
    public int penShade() { return shade; }
    public boolean sundayStart() { return sunday; }
    public boolean toolbar() { return toolbar; }
    public int mood(LocalDate d) { return moods.getInt(d.toString(), -1); }
    public int[] moodTotals() {
        int[] n = new int[5];
        for (Object v : moods.getAll().values())
            if (v instanceof Integer && (Integer) v >= 0 && (Integer) v < 5) n[(Integer) v]++;
        return n;
    }
    public String backupFolder() { return backup.folder(); }
    public String backupStatus() { return backup.status(); }

    /** Called when the app comes back to the screen. */
    /** Save the page, then copy what changed to the backup folder once every queued save has landed. */
    void backUp() {
        flush();
        io.execute(new Runnable() { public void run() { backup.backUp(); } });
    }

    void restore(final Runnable done) {
        flush();
        io.execute(new Runnable() { public void run() {
            backup.restore(new Runnable() { public void run() {
                weather.reload();
                undos.clear();
                redos.clear();
                load();
                pushInk();
                invalidate();
                done.run();
            } });
        } });
    }

    void resumed() {
        LocalDate now = LocalDate.now();
        if (!now.equals(today)) {
            boolean wasToday = page.equals("day:" + Pages.clamp(today));
            today = now;
            if (wasToday) show("day:" + Pages.clamp(today));
            invalidate();
        }
        weather.refresh(false);
    }

    // ---------- pages ----------
    void show(String id) {
        if (id.equals(page)) return;
        flush();
        page = id;
        undos.clear();
        redos.clear();
        menu = false;
        loop = null;
        layout = layoutOf(id);
        load();
        applyPen();
        if (id.equals("notes")) loadThumbs();
        invalidate();
        weather.refresh(false);
    }

    /** Tap targets and writing areas are known before the page is drawn. */
    private Pages.Layout layoutOf(String id) {
        Bitmap scratch = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        return Pages.draw(new AndroidGfx(new Canvas(scratch)), this, id);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w <= 0 || h <= 0) return;
        scale = Math.min(w / (float) Pages.W, h / (float) Pages.H);
        flush();
        ink = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        layout = layoutOf(page);
        load();
        applyPen();
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.WHITE);
        c.save();
        c.scale(scale, scale);
        layout = Pages.draw(new AndroidGfx(c), this, page);
        if (page.equals("notes") && !menu) drawThumbs(c);
        c.restore();
        if (pen == null && ink != null) c.drawBitmap(ink, 0, 0, null); // no firmware layer: show the ink ourselves
        drawSelection(c);
    }

    // ---------- what each memo holds, shown in its box on the Notes page ----------

    /** A memo's handwritten title, or if it has none, a miniature of its page. */
    private static final class Thumb {
        final long stamp; final Bitmap picture; final RectF at; // at: design units
        Thumb(long stamp, Bitmap picture, RectF at) { this.stamp = stamp; this.picture = picture; this.at = at; }
    }
    private final Map<Integer, Thumb> thumbs = new ConcurrentHashMap<>();

    private void drawThumbs(Canvas c) {
        Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (Thumb t : thumbs.values()) if (t.picture != null) c.drawBitmap(t.picture, null, t.at, smooth);
    }

    /** Runs behind any queued save, so the pictures are of what is on disk now. */
    private void loadThumbs() {
        io.execute(new Runnable() { public void run() {
            for (int n = 1; n <= 16; n++) {
                File f = file("memo:" + n);
                if (!f.exists()) { thumbs.remove(n); continue; }
                Thumb old = thumbs.get(n);
                if (old != null && old.stamp == f.lastModified()) continue;
                thumbs.put(n, thumbOf(n, f));
                postInvalidate();
            }
        } });
    }

    private Thumb thumbOf(int n, File f) {
        long stamp = f.lastModified();
        BitmapFactory.Options half = new BitmapFactory.Options();
        half.inSampleSize = 2;
        Bitmap memo = BitmapFactory.decodeFile(f.getPath(), half);
        if (memo == null) return new Thumb(stamp, null, null);
        float unit = memo.getWidth() / (float) Pages.W; // bitmap pixels per design unit
        float x = 28 + (n - 1) % 4 * 205.5f, y = 174 + (n - 1) / 4 * 269; // the box, as Pages lays it out
        Thumb t = fitted(memo, unit, new RectF(96, 148, 852, 194), 40, new RectF(x + 10, y + 36, x + 195, y + 106), stamp);
        if (t == null) t = fitted(memo, unit, new RectF(28, 194, 852, 1250), 0, new RectF(x + 10, y + 40, x + 195, y + 245), stamp);
        memo.recycle();
        return t != null ? t : new Thumb(stamp, null, null);
    }

    /**
     * The handwriting inside one part of a memo page, trimmed and scaled into a space; null if there is none.
     * Strokes that run on below the part, like the tail of a g, are followed for up to {@code tail} units.
     */
    private static Thumb fitted(Bitmap memo, float unit, RectF part, float tail, RectF space, long stamp) {
        Rect r = new Rect((int) (part.left * unit), (int) (part.top * unit), (int) (part.right * unit), (int) (part.bottom * unit));
        if (!r.intersect(0, 0, memo.getWidth(), memo.getHeight())) return null;
        int[] px = new int[r.width() * r.height()];
        memo.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height());
        int left = r.width(), top = r.height(), right = -1, bottom = -1, marked = 0;
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 < 60) continue;
            int cx = i % r.width(), cy = i / r.width();
            left = Math.min(left, cx); right = Math.max(right, cx);
            top = Math.min(top, cy); bottom = Math.max(bottom, cy);
            marked++;
        }
        if (marked < 20) return null; // a stray dot is not a title
        if (bottom >= r.height() - 2 && tail > 0) {
            int[] row = new int[r.width()];
            int stop = Math.min(memo.getHeight(), r.bottom + (int) (tail * unit));
            for (int y = r.bottom; y < stop; y++) {
                memo.getPixels(row, 0, r.width(), r.left, y, r.width(), 1);
                boolean inked = false;
                for (int cx = left; cx <= right; cx++) inked |= row[cx] >>> 24 >= 60;
                if (!inked) break;
                bottom = y - r.top;
            }
        }
        int w = right - left + 1, h = bottom - top + 1;
        float fit = Math.min(1 / unit, Math.min(space.width() / w, space.height() / h)); // never larger than written
        int tw = Math.max(1, Math.round(w * fit * unit)), th = Math.max(1, Math.round(h * fit * unit));
        Bitmap cut = Bitmap.createBitmap(memo, r.left + left, r.top + top, w, h);
        Bitmap small = Bitmap.createScaledBitmap(cut, tw, th, true);
        if (cut != memo && cut != small) cut.recycle();
        return new Thumb(stamp, small, new RectF(space.left, space.top, space.left + w * fit, space.top + h * fit));
    }

    private RectF liftedRect() {
        float x = lift.r.left + moveX, y = lift.r.top + moveY;
        return new RectF(x - 8, y - 8, x + lift.r.width() + 8, y + lift.r.height() + 8);
    }

    private RectF binRect() {
        RectF r = liftedRect();
        float size = 56 * scale;
        float x = Math.min(r.right - size * 0.2f, getWidth() - size - 4), y = Math.max(r.top - size - 4, 90 * scale);
        return new RectF(x, y, x + size, y + size);
    }

    private void drawSelection(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setPathEffect(new DashPathEffect(new float[]{12, 8}, 0));
        if (loop != null) c.drawPath(loop, p);
        if (lifted == null) return;
        c.drawBitmap(lifted, lift.r.left + moveX, lift.r.top + moveY, null);
        c.drawRect(liftedRect(), p);
        p.setPathEffect(null);
        RectF bin = binRect();
        Paint white = new Paint();
        white.setColor(Color.WHITE);
        c.drawRect(bin, white);
        c.drawRect(bin, p);
        float cx = bin.centerX(), cy = bin.centerY(), s = bin.width() * 0.22f;
        c.drawRect(cx - s, cy - s * 0.6f, cx + s, cy + s * 1.2f, p);
        c.drawLine(cx - s * 1.3f, cy - s * 0.6f, cx + s * 1.3f, cy - s * 0.6f, p);
        c.drawLine(cx - s * 0.4f, cy - s, cx + s * 0.4f, cy - s, p);
    }

    // ---------- ink ----------
    private File file(String id) {
        File dir = new File(getContext().getFilesDir(), "ink");
        dir.mkdirs();
        return new File(dir, id.replace(':', '_') + ".png");
    }

    /** Columns move with the week start, so a month keeps separate handwriting for each. */
    private String inkId() { return sunday && page.startsWith("month:") ? page + "-sun" : page; }

    private void load() {
        if (ink == null) return;
        ink.eraseColor(0);
        String id = inkId();
        Bitmap b = saving.get(id);
        if (b == null && file(id).exists()) b = BitmapFactory.decodeFile(file(id).getPath());
        if (b != null) new Canvas(ink).drawBitmap(b, 0, 0, null);
        pushInk();
    }

    void flush() {
        removeCallbacks(saver);
        putBack();
        if (!dirty || ink == null) return;
        dirty = false;
        final String id = inkId();
        final File f = file(id);
        final Bitmap snap = ink.copy(Bitmap.Config.ARGB_8888, false);
        saving.put(id, snap);
        io.execute(new Runnable() { public void run() {
            try {
                File tmp = new File(f.getPath() + ".tmp"); // write aside, then swap: a crash never leaves half a page
                FileOutputStream o = new FileOutputStream(tmp);
                snap.compress(Bitmap.CompressFormat.PNG, 100, o);
                o.getFD().sync();
                o.close();
                if (!tmp.renameTo(f)) throw new Exception("rename failed");
                saving.remove(id, snap);
            } catch (Exception e) { Log.w("Hibi", "ink save failed: " + e); }
        } });
    }

    private void changedInk() {
        dirty = true;
        removeCallbacks(saver);
        postDelayed(saver, 2000);
    }

    private int[] pixels(Rect r) {
        int[] px = new int[r.width() * r.height()];
        ink.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height());
        return px;
    }

    private void paste(Rect r, int[] px) { ink.setPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height()); }

    private void record(Edit... edits) {
        List<Edit> step = new ArrayList<>();
        for (Edit e : edits) step.add(e);
        undos.add(step);
        redos.clear();
        // At most 30 steps, and no more than about six full pages of pixels.
        long held = 0;
        for (List<Edit> s : undos) for (Edit e : s) held += e.before.length * 2L;
        while (undos.size() > 1 && (undos.size() > 30 || held > 6L * ink.getWidth() * ink.getHeight()))
            for (Edit e : undos.remove(0)) held -= e.before.length * 2L;
    }

    private void step(boolean back) {
        putBack();
        List<List<Edit>> from = back ? undos : redos, to = back ? redos : undos;
        if (from.isEmpty()) return;
        List<Edit> s = from.remove(from.size() - 1);
        for (int i = 0; i < s.size(); i++) {
            Edit e = s.get(back ? s.size() - 1 - i : i);
            paste(e.r, back ? e.before : e.after);
        }
        to.add(s);
        changedInk();
        pushInk();
        invalidate();
    }

    private void strokeDone(int[] px, Rect r, int bw, int bh) {
        if (ink == null || bw != ink.getWidth() || bh != ink.getHeight()) {
            Log.w("Hibi", "pen surface " + bw + "x" + bh + " does not match the page");
            return;
        }
        int[] before = pixels(r);
        // Pencil and highlighter keep their own texture; the line pens are repainted in the chosen gray.
        if (!penErases && shade != 0 && style != 4 && style != 5) {
            int gray = Pages.SHADE_GRAY[shade], rgb = (gray << 16) | (gray << 8) | gray;
            for (int i = 0; i < px.length; i++) {
                int a = px[i] >>> 24;
                if (a != 0 && px[i] != before[i] && a >= before[i] >>> 24) px[i] = (px[i] & 0xFF000000) | rgb;
            }
            removeCallbacks(recolour);
            postDelayed(recolour, 700);
        }
        paste(r, px);
        record(new Edit(r, before, px));
        changedInk();
    }

    /** Lift the ink inside the loop so it can be dragged or binned. */
    private void liftLoop() {
        RectF bounds = new RectF();
        loop.close();
        loop.computeBounds(bounds, true);
        Rect r = new Rect();
        bounds.roundOut(r);
        Path drawn = loop;
        loop = null;
        if (!r.intersect(0, 0, ink.getWidth(), ink.getHeight()) || r.width() < 6 || r.height() < 6) return;
        Bitmap mask = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(mask);
        mc.translate(-r.left, -r.top);
        Paint fill = new Paint();
        fill.setColor(Color.WHITE);
        mc.drawPath(drawn, fill);
        int w = r.width(), h = r.height();
        int[] in = new int[w * h];
        mask.getPixels(in, 0, w, 0, 0, w, h);
        int[] px = pixels(r);
        int left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (in[i] >>> 24 == 0 || px[i] >>> 24 == 0) continue;
            left = Math.min(left, x); right = Math.max(right, x);
            top = Math.min(top, y); bottom = Math.max(bottom, y);
        }
        if (right < 0) return;
        Rect tight = new Rect(r.left + left, r.top + top, r.left + right + 1, r.top + bottom + 1);
        int tw = tight.width(), th = tight.height();
        int[] before = pixels(tight), after = before.clone(), taken = new int[tw * th];
        for (int y = 0; y < th; y++) for (int x = 0; x < tw; x++) {
            int i = y * tw + x, m = (top + y) * w + left + x;
            if (in[m] >>> 24 != 0 && before[i] >>> 24 != 0) { taken[i] = before[i]; after[i] = 0; }
        }
        lifted = Bitmap.createBitmap(taken, tw, th, Bitmap.Config.ARGB_8888);
        lift = new Edit(tight, before, after);
        moveX = moveY = 0;
        paste(tight, after);
        pushInk();
    }

    /** Set lifted ink down where it was dragged to. */
    private void putBack() {
        if (lifted == null) return;
        boolean moved = Math.abs(moveX) > 1 || Math.abs(moveY) > 1;
        int w = lifted.getWidth(), h = lifted.getHeight();
        if (!moved) paste(lift.r, lift.before);
        else {
            int x = Math.max(0, Math.min(ink.getWidth() - w, (int) (lift.r.left + moveX)));
            int y = Math.max(0, Math.min(ink.getHeight() - h, (int) (lift.r.top + moveY)));
            Rect r = new Rect(x, y, x + w, y + h);
            int[] before = pixels(r), after = before.clone(), taken = new int[w * h];
            lifted.getPixels(taken, 0, w, 0, 0, w, h);
            for (int i = 0; i < after.length; i++) if (taken[i] >>> 24 != 0) after[i] = taken[i];
            paste(r, after);
            record(lift, new Edit(r, before, after));
            changedInk();
        }
        lifted = null;
        lift = null;
        dragging = false;
        pushInk();
        invalidate();
    }

    private void binSelection() {
        record(lift);
        lifted = null;
        lift = null;
        changedInk();
        invalidate();
    }

    private boolean lassoTouch(MotionEvent ev, boolean isPen, float x, float y) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            if (lifted != null) {
                if (binRect().contains(x, y)) { binSelection(); return true; }
                if (liftedRect().contains(x, y)) { dragging = true; dragX = x - moveX; dragY = y - moveY; return true; }
                putBack();
            }
            if (!isPen || !writableAt(x, y)) return false;
            tracking = false;
            loop = new Path();
            loop.moveTo(x, y);
            invalidate();
            return true;
        }
        if (dragging) {
            if (a == MotionEvent.ACTION_MOVE) { moveX = x - dragX; moveY = y - dragY; invalidate(); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) dragging = false;
            return true;
        }
        if (loop == null) return false;
        for (int i = 0; i < ev.getHistorySize(); i++) loop.lineTo(ev.getHistoricalX(i), ev.getHistoricalY(i));
        loop.lineTo(x, y);
        if (a == MotionEvent.ACTION_UP) liftLoop();
        else if (a == MotionEvent.ACTION_CANCEL) loop = null;
        invalidate();
        return true;
    }

    // ---------- pen engine ----------
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(new Runnable() { public void run() {
            if (pen != null) return;
            pen = PenEngine.create(PlannerView.this, new PenEngine.Listener() {
                public void onStrokeFinished(int[] px, Rect r, int bw, int bh) { strokeDone(px, r, bw, bh); }
            });
            if (pen != null) { applyPen(); pushInk(); }
            invalidate();
        } });
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        forwarding = false;
        if (pen != null) pen.setEnabled(hasFocus);
        if (!hasFocus) flush(); else pushInk();
    }

    private void pushInk() { pushInkTry(++loadGen, 0); }

    private void pushInkTry(final int gen, final int attempt) {
        if (pen == null || ink == null || gen != loadGen) return;
        if (!isAttachedToWindow() || !pen.isReady()) {
            if (attempt < 60) postDelayed(new Runnable() { public void run() { pushInkTry(gen, attempt + 1); } }, 50);
            return;
        }
        Bitmap shown = ink.copy(Bitmap.Config.ARGB_8888, true); // the engine keeps and later recycles what it is given
        if (menu) { // the ink layer must not paint over the open pen menu
            Paint clear = new Paint();
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            Pages.Box b = Pages.MENU;
            new Canvas(shown).drawRect(b.x * scale, b.y * scale, (b.x + b.w) * scale, (b.y + b.h) * scale, clear);
        }
        pen.load(shown);
        pen.setBitmapVisible(true);
        applyPen();
    }

    private void setTool(boolean erase) {
        penErases = erase;
        if (pen == null) return;
        if (erase) pen.setEraser(); else pen.setPen(STYLE_TYPE[style], WIDTH_PX[thick] * STYLE_SCALE[style], Color.BLACK);
    }

    private void applyPen() {
        if (pen == null) return;
        setTool(tool == Pages.ERASER);
        List<Rect> rs = new ArrayList<>();
        if (!menu && tool != Pages.LASSO) for (Pages.Box b : layout.writable)
            rs.add(new Rect((int) (b.x * scale), (int) (b.y * scale), (int) ((b.x + b.w) * scale), (int) ((b.y + b.h) * scale)));
        if (rs.isEmpty()) rs.add(new Rect(0, 0, 1, 1));
        pen.setWritableRects(rs);
    }

    private boolean writableAt(float x, float y) {
        for (Pages.Box b : layout.writable) if (b.has(x / scale, y / scale)) return true;
        return false;
    }

    // ---------- the Manta's slide bar: up the left edge of the frame undoes, down redoes ----------
    // The app gets the bar as one key (scan code 191) with no direction, and the movement as a finger
    // stroke along the very edge of the screen. The two can arrive in either order.
    private static final int SLIDE_SCAN_CODE = 191, SLIDE_GRACE_MS = 300;
    private boolean slideDown, slideUsed, edgeStroke;
    private long slideUpMs, edgeMs;
    private int edgeWay; // a stroke still waiting for its key: -1 up, 1 down
    private float edgeY;

    boolean slideKey(KeyEvent e) {
        if (e.getScanCode() != SLIDE_SCAN_CODE) return false;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            slideDown = false;
            slideUpMs = e.getEventTime();
        } else if (e.getRepeatCount() == 0) {
            slideDown = true;
            slideUsed = false;
            if (edgeWay != 0 && e.getEventTime() - edgeMs < SLIDE_GRACE_MS) slide(edgeWay);
        }
        return true;
    }

    private void slide(int way) {
        slideUsed = true;
        edgeWay = 0;
        Log.i("Hibi", way < 0 ? "slide: undo" : "slide: redo");
        step(way < 0);
    }

    private boolean edgeTouch(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            edgeStroke = ev.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && ev.getX() < 24 * scale;
            edgeY = ev.getY();
        }
        if (!edgeStroke) return false;
        float dy = ev.getY() - edgeY;
        if (a == MotionEvent.ACTION_UP && Math.abs(dy) > 30 * scale) {
            int way = dy < 0 ? -1 : 1;
            long now = ev.getEventTime();
            if (slideDown || now - slideUpMs < SLIDE_GRACE_MS) {
                if (!slideUsed) slide(way); // one step for each press of the bar
            } else {
                edgeWay = way;
                edgeMs = now;
            }
        }
        return true;
    }

    // ---------- two fingers, tapped twice, hide or show the toolbar ----------
    private static final int TAP_MS = 350, DOUBLE_TAP_MS = 500;
    private final float[] fingerX = new float[2], fingerY = new float[2];
    private final int[] fingerId = new int[2];
    private boolean twoFingers, fingersStill;
    private long fingersDownMs, lastTwoTapMs;

    /** True once a second finger is down, so the pair is never read as a tap or a page swipe. */
    private boolean twoFingerTouch(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            twoFingers = false;
            fingersStill = true;
            fingersDownMs = ev.getEventTime();
        }
        int i = ev.getActionIndex();
        if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && ev.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER) {
            int n = ev.getPointerCount() - 1;
            if (n > 1) fingersStill = false;
            else {
                fingerId[n] = ev.getPointerId(i);
                fingerX[n] = ev.getX(i);
                fingerY[n] = ev.getY(i);
                if (n == 1) { twoFingers = true; tracking = false; }
            }
        }
        if (!twoFingers) return false;
        for (int n = 0; n < 2; n++) {
            int p = ev.findPointerIndex(fingerId[n]);
            if (p >= 0 && Math.hypot(ev.getX(p) - fingerX[n], ev.getY(p) - fingerY[n]) > 40 * scale) fingersStill = false;
        }
        if (a == MotionEvent.ACTION_UP) {
            twoFingers = false;
            long now = ev.getEventTime();
            if (!fingersStill || now - fingersDownMs > TAP_MS) lastTwoTapMs = 0;
            else if (lastTwoTapMs != 0 && now - lastTwoTapMs < DOUBLE_TAP_MS) {
                lastTwoTapMs = 0;
                toggleToolbar();
            } else lastTwoTapMs = now;
        }
        return true;
    }

    private void toggleToolbar() {
        toolbar = !toolbar;
        prefs.edit().putBoolean("toolbar", toolbar).apply();
        if (menu) setMenu(false);
        layout = layoutOf(page);
        invalidate();
    }

    // ---------- touch ----------
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        int type = ev.getToolType(0), a = ev.getActionMasked();
        boolean isPen = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
        if (edgeTouch(ev)) return true;
        if (isPen) lastPenMs = ev.getEventTime();
        else if (ev.getEventTime() - lastPenMs < 700) { tracking = false; return true; } // palm resting while writing

        if (!isPen && twoFingerTouch(ev)) return true;
        if (tool == Pages.LASSO && !menu && ink != null && lassoTouch(ev, isPen, x, y)) return true;
        if (isPen) {
            if (forwarding) {
                if (pen != null) pen.forward(ev); else softStroke(ev, x, y);
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    forwarding = false;
                    if (pen == null) softDone();
                }
                return true;
            }
            if (a == MotionEvent.ACTION_DOWN && !menu && tool != Pages.LASSO && writableAt(x, y)) {
                tracking = false;
                boolean erase = tool == Pages.ERASER || type == MotionEvent.TOOL_TYPE_ERASER;
                if (erase != penErases) setTool(erase);
                if (pen != null) {
                    if (pen.isWriting()) { // a lost pen-up left the engine mid-stroke
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        pen.forward(cancel);
                        cancel.recycle();
                    }
                    pen.forward(ev);
                } else if (ink != null) {
                    lastX = x; lastY = y;
                    softBefore = pixels(new Rect(0, 0, ink.getWidth(), ink.getHeight()));
                }
                forwarding = true;
                return true;
            }
        }

        if (a == MotionEvent.ACTION_DOWN) { downX = x; downY = y; tracking = true; }
        else if (a == MotionEvent.ACTION_CANCEL) tracking = false;
        else if (a == MotionEvent.ACTION_UP && tracking) {
            tracking = false;
            float dx = x - downX, dy = y - downY, slop = 30 * scale;
            if (!isPen && Math.abs(dx) > 120 * scale && Math.abs(dy) < Math.abs(dx) / 2) show(Pages.neighbor(page, dx < 0 ? 1 : -1, today));
            else if (Math.abs(dx) < slop && Math.abs(dy) < slop) tapped(downX / scale, downY / scale);
        }
        return true;
    }

    private void softDone() {
        if (ink == null || softBefore == null) return;
        Rect all = new Rect(0, 0, ink.getWidth(), ink.getHeight());
        record(new Edit(all, softBefore, pixels(all)));
        softBefore = null;
        changedInk();
    }

    /** Plain drawing for devices without the Supernote pen engine. */
    private void softStroke(MotionEvent ev, float x, float y) {
        if (ink == null) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(penErases ? 42 : 3 + 4 * ev.getPressure());
        if (penErases) p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        new Canvas(ink).drawLine(lastX, lastY, x, y, p);
        lastX = x; lastY = y;
        invalidate();
    }

    private void tapped(float x, float y) {
        for (int i = layout.taps.size() - 1; i >= 0; i--) {
            Pages.Box b = layout.taps.get(i);
            if (!b.has(x, y)) continue;
            String t = b.target;
            if (menu && !Pages.MENU.has(x, y)) break; // a tap outside the menu only closes it
            if (t.equals("@prev")) show(Pages.neighbor(page, -1, today));
            else if (t.equals("@next")) show(Pages.neighbor(page, 1, today));
            else if (t.equals("@pen")) { if (tool == Pages.PEN) setMenu(true); else choose(Pages.PEN); }
            else if (t.equals("@eraser")) choose(Pages.ERASER);
            else if (t.equals("@lasso")) choose(Pages.LASSO);
            else if (t.startsWith("@style:")) {
                style = Integer.parseInt(t.substring(7));
                if (style == 5 && shade == 0) shade = 5; // a highlighter starts light
                else if (style != 5 && shade == 5) shade = 0;
                penChanged();
            }
            else if (t.startsWith("@width:")) { thick = Integer.parseInt(t.substring(7)); penChanged(); }
            else if (t.startsWith("@shade:")) { shade = Integer.parseInt(t.substring(7)); penChanged(); }
            else if (t.startsWith("@week:")) {
                sunday = t.endsWith("sun");
                prefs.edit().putBoolean("sunday", sunday).apply();
                invalidate();
            }
            else if (t.equals("@city")) act.askCity();
            else if (t.startsWith("@mood:")) { // the chosen face again clears it
                String[] p = t.split(":");
                int level = Integer.parseInt(p[2]);
                if (moods.getInt(p[1], -1) == level) moods.edit().remove(p[1]).apply();
                else moods.edit().putInt(p[1], level).apply();
                invalidate();
            }
            else if (t.equals("@backup:choose")) act.chooseFolder();
            else if (t.equals("@backup:now")) backUp();
            else if (t.equals("@backup:restore")) act.askRestore();
            else if (t.startsWith("@unit:")) weather.setUnit(t.substring(6));
            else if (t.equals("@refresh")) weather.refresh(true);
            else if (!t.startsWith("@")) show(t);
            return;
        }
        if (menu) setMenu(false);
    }

    private void choose(int which) {
        putBack();
        tool = which;
        applyPen();
        invalidate();
    }

    private void setMenu(boolean open) {
        menu = open;
        layout = layoutOf(page);
        pushInk();
        applyPen();
        invalidate();
    }

    private void penChanged() {
        prefs.edit().putInt("style", style).putInt("thick", thick).putInt("shade", shade).apply();
        applyPen();
        invalidate();
    }
}
