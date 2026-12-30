package com.hibi;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.Month;
import java.time.format.TextStyle;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every page of the planner: what it looks like, what can be tapped and where the pen may write.
 * Pages are named by id ("day:2027-01-01", "month:2027-01", "memo:03", ...). Layout is in 952 x 1271 units.
 */
public final class Pages {
    public static final int W = 952, H = 1271;
    public static final LocalDate FIRST = LocalDate.of(2000, 1, 1), LAST = LocalDate.of(2099, 12, 31);

    private static final int INK = 34, DARK = 58, MID = 100, SOFT = 150, RULE = 165, HAIR = 200, TINT = 240, WHITE = 255;
    private static final float L = 28, R = 850;

    public static final class Box {
        public final float x, y, w, h;
        public final String target;
        Box(float x, float y, float w, float h, String target) { this.x = x; this.y = y; this.w = w; this.h = h; this.target = target; }
        public boolean has(float px, float py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    /** What the pages need to know from outside. */
    public interface Info {
        LocalDate today();
        Wx weather(LocalDate d);
        String city();
        String unit();
        int mood(LocalDate d); // 0 (low) to 4 (high), or -1
        int[] moodTotals(); // how often each, over every day recorded
        String backupFolder(); // empty until one is chosen
        String backupStatus();
        java.time.ZoneId zone(); // where the moon is seen from
        String status();
        int tool();
        boolean penMenu();
        int penStyle();
        int penThick();
        int penShade();
        boolean sundayStart();
        boolean toolbar();
    }

    public static final int PEN = 0, ERASER = 1, LASSO = 2;
    public static final String[] STYLES = {"Calligraphy", "Fountain", "Ballpoint", "Fineliner", "Pencil", "Highlighter"};
    public static final String[] WIDTHS = {"Ultra fine", "Fine", "Medium", "Medium bold", "Bold"};
    public static final String[] SHADES = {"Black", "Dark", "Gray", "Light", "Red", "Yellow", "Blue", "Green"};
    public static final int[] SHADE_GRAY = {0x00, 0x48, 0xA0, 0xCC, 0x68, 0xB8, 0x28, 0x88};
    /** Where the pen menu opens. */
    public static final Box MENU = new Box(28, 150, 822, 420, "");

    public static final class Layout {
        public final List<Box> taps = new ArrayList<>();
        public final List<Box> writable = new ArrayList<>();
    }

    private final Gfx g;
    private final Info info;
    private final Layout out = new Layout();

    private Pages(Gfx g, Info info) { this.g = g; this.info = info; }

    public static Layout draw(Gfx g, Info info, String id) {
        Pages p = new Pages(g, info);
        p.page(id);
        return p.out;
    }

    // ---------- page ids ----------
    private static String kind(String id) { int i = id.indexOf(':'); return i < 0 ? id : id.substring(0, i); }
    private static String arg(String id) { int i = id.indexOf(':'); return i < 0 ? "" : id.substring(i + 1); }

    public static LocalDate clamp(LocalDate d) { return d.isBefore(FIRST) ? FIRST : d.isAfter(LAST) ? LAST : d; }
    private static boolean inRange(LocalDate d) { return !d.isBefore(FIRST) && !d.isAfter(LAST); }
    private static boolean yearOk(int y) { return y >= FIRST.getYear() && y <= LAST.getYear(); }
    public static LocalDate weekStart(LocalDate d, boolean sunday) {
        return d.with(TemporalAdjusters.previousOrSame(sunday ? DayOfWeek.SUNDAY : DayOfWeek.MONDAY));
    }
    /** ISO week number; a Sunday-start week takes the number of the Monday inside it. */
    private static int weekNumber(LocalDate start) {
        return (start.getDayOfWeek() == DayOfWeek.SUNDAY ? start.plusDays(1) : start).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    /** The month a page belongs to (for the spine highlight and the Months tab), or null. */
    private static YearMonth monthOf(String id) {
        String k = kind(id), a = arg(id);
        if (k.equals("month") || k.equals("index")) return YearMonth.parse(a);
        if (k.equals("day")) return YearMonth.from(LocalDate.parse(a));
        if (k.equals("week")) return YearMonth.from(clamp(LocalDate.parse(a).plusDays(3)));
        return null;
    }

    private static final String[] YEARLY = {"year", "glance", "plan", "ahead", "life", "my100", "good", "habit", "wellness", "reading", "watching", "review", "mood"};

    /** The year the side tabs show. */
    private static int yearOf(String id, LocalDate today) {
        YearMonth m = monthOf(id);
        if (m != null) return m.getYear();
        for (String k : YEARLY) if (k.equals(kind(id))) return Integer.parseInt(arg(id).split(":")[0]);
        return clamp(today).getYear();
    }

    private static final String[] LIFE = {"my100:1", "my100:2", "my100:3", "good:1", "good:2", "habit", "wellness", "reading", "watching", "contacts:1", "contacts:2", "review", "mood"};
    private static final String[] LIFE_NAMES = {"My 100 1", "My 100 2", "My 100 3", "Good things 1", "Good things 2", "66 days", "Wellness", "Reading", "Watching", "Contacts 1", "Contacts 2", "Year review", "Mood"};

    /** Life pages are one set per year, except contacts, which carry over. */
    private static String lifeId(int i, int year) {
        String[] p = LIFE[i].split(":");
        if (p[0].equals("contacts")) return LIFE[i];
        return p[0] + ":" + year + (p.length > 1 ? ":" + p[1] : "");
    }

    /** The page before (step -1) or after (step +1) this one. */
    public static String neighbor(String id, int step, LocalDate today) {
        String k = kind(id), a = arg(id);
        if (k.equals("day")) return "day:" + clamp(LocalDate.parse(a).plusDays(step));
        if (k.equals("week")) {
            LocalDate d = LocalDate.parse(a).plusWeeks(step);
            return d.isBefore(FIRST.minusDays(6)) || d.isAfter(LAST) ? id : "week:" + d;
        }
        if (k.equals("month") || k.equals("index")) {
            YearMonth m = YearMonth.parse(a).plusMonths(step);
            return yearOk(m.getYear()) ? k + ":" + m : id;
        }
        if (k.equals("year") || k.equals("plan") || k.equals("ahead") || k.equals("life")) {
            int y = Integer.parseInt(a) + step;
            return yearOk(y) ? k + ":" + y : id;
        }
        if (k.equals("glance")) {
            String[] p = a.split(":");
            int half = Integer.parseInt(p[0]) * 2 + Integer.parseInt(p[1]) + step;
            return yearOk(half / 2) ? "glance:" + half / 2 + ":" + half % 2 : id;
        }
        if (k.equals("memo")) {
            int n = Integer.parseInt(a) + step;
            return n < 1 || n > 16 ? "notes" : "memo:" + n;
        }
        int year = yearOf(id, today);
        for (int i = 0; i < LIFE.length; i++)
            if (lifeId(i, year).equals(id)) return i + step < 0 || i + step >= LIFE.length ? "life:" + year : lifeId(i + step, year);
        String[] main = {"home", "settings", "guide"};
        for (int i = 0; i < main.length; i++) if (main[i].equals(id)) return main[(i + step + main.length) % main.length];
        return id;
    }

    // ---------- shared pieces ----------
    private void tap(float x, float y, float w, float h, String target) { out.taps.add(new Box(x, y, w, h, target)); }
    private void write(float x, float y, float w, float h) { out.writable.add(new Box(x, y, w, h, "")); }
    private void text(String s, float x, float y, float size, int gray, int style) { g.text(s, x, y, size, gray, style, Gfx.LEFT); }
    private void center(String s, float x, float y, float size, int gray, int style) { g.text(s, x, y, size, gray, style, Gfx.CENTER); }
    private void label(String s, float x, float y) { text(s, x, y, 18, MID, Gfx.BOLD | Gfx.SPACED); }
    private void rule(float x1, float x2, float y) { g.line(x1, y, x2, y, RULE, 2); }

    private void button(float x, float y, float w, float h, String name, String target, boolean selected) {
        if (selected) g.fill(x, y, w, h, 6, DARK); else g.stroke(x, y, w, h, 6, MID, 1.5f);
        center(name, x + w / 2, y + h / 2 + 7, 20, selected ? WHITE : INK, Gfx.BOLD);
        if (target != null) tap(x, y, w, h, target);
    }

    private void tile(float x, float y, float w, float h, String name, String target) {
        g.fill(x, y, w, h, 6, TINT);
        center(name, x + w / 2, y + h / 2 + 7, 20, INK, Gfx.BOLD);
        tap(x, y, w, h, target);
    }

    private void chrome(String id) {
        String k = kind(id);
        String tab = k.equals("home") ? "Home"
                : k.equals("year") || k.equals("glance") || k.equals("plan") || k.equals("ahead") ? "Year"
                : k.equals("month") || k.equals("index") || k.equals("week") || k.equals("day") ? "Months"
                : k.equals("notes") || k.equals("memo") ? "Notes"
                : k.equals("guide") || k.equals("settings") ? "Guide" : "Life";
        LocalDate today = clamp(info.today());
        YearMonth here = monthOf(id);
        String months = "month:" + (here != null ? here : YearMonth.from(today));
        String[] names = {"Home", "Year", "Months", "Life", "Notes", "Guide"};
        int year = yearOf(id, info.today());
        String[] targets = {"home", "year:" + year, months, "life:" + year, "notes", "guide"};
        float tw = (R - L) / 6;
        g.stroke(L, 25, R - L, 56, 6, MID, 1.5f);
        for (int i = 0; i < 6; i++) {
            float x = L + i * tw;
            boolean on = names[i].equals(tab);
            if (on) g.fill(x, 25, tw, 56, 6, DARK);
            else if (i > 0 && !names[i - 1].equals(tab)) g.line(x, 39, x, 67, HAIR, 1.5f);
            center(names[i], x + tw / 2, 60, 20, on ? WHITE : INK, Gfx.BOLD);
            tap(x, 15, tw, 72, targets[i]);
        }

        g.fill(878, 0, W - 878, H, 0, TINT);
        g.fill(873, 0, 5, H, 0, 110);
        boolean yearOn = tab.equals("Year");
        if (yearOn) g.fill(878, 14, 74, 82, 0, DARK);
        center("年", 915, 52, 23, yearOn ? WHITE : INK, Gfx.SERIF);
        center(String.valueOf(year), 915, 82, 18, yearOn ? WHITE : MID, Gfx.BOLD);
        tap(873, 10, 79, 90, "year:" + year);
        // The year's months, with a step back and forward a year at either end.
        for (int i = 0; i < 14; i++) {
            YearMonth m = YearMonth.of(year, 1).plusMonths(i - 1);
            if (!yearOk(m.getYear())) continue;
            float top = 100 + i * 82.8f;
            boolean on = m.equals(here);
            if (on) g.fill(878, top, 74, 80, 0, DARK);
            if (i == 0 || i == 13) {
                center(i == 0 ? "‹" : "›", 915, top + 38, 30, INK, Gfx.BOLD);
                center(String.valueOf(m.getYear()), 915, top + 65, 18, MID, Gfx.BOLD);
            } else {
                center(String.format(Locale.US, "%02d", i), 915, top + 40, 22, on ? WHITE : INK, Gfx.BOLD);
                center(m.getMonth().getDisplayName(TextStyle.SHORT, Locale.US).toUpperCase(Locale.US), 915, top + 65, 18, on ? WHITE : MID, Gfx.BOLD);
            }
            tap(873, top, 79, 82.8f, "month:" + m);
        }
    }

    private void circleButton(float cx, String target, boolean on) {
        if (on) g.disc(cx, 119, 25, DARK); else g.ring(cx, 119, 25, MID, 1.5f);
        tap(cx - 29, 90, 58, 58, target);
    }

    /** Page arrows, plus pen, eraser and lasso on pages that take handwriting. Undo and redo are the bezel gesture. */
    private void controls(boolean handwriting) {
        if (!info.toolbar()) return;
        circleButton(767, "@prev", false);
        g.line(771, 110, 762, 119, INK, 2.5f); g.line(762, 119, 771, 128, INK, 2.5f);
        circleButton(825, "@next", false);
        g.line(821, 110, 830, 119, INK, 2.5f); g.line(830, 119, 821, 128, INK, 2.5f);
        if (!handwriting) return;
        circleButton(593, "@pen", info.tool() == PEN);
        int c = info.tool() == PEN ? WHITE : INK;
        g.line(584, 128, 588, 118, c, 2.5f); g.line(584, 128, 594, 124, c, 2.5f);
        g.line(588, 118, 601, 105, c, 2.5f); g.line(594, 124, 607, 111, c, 2.5f);
        g.line(601, 105, 607, 111, c, 2.5f); g.line(588, 118, 594, 124, c, 2.5f);
        circleButton(651, "@eraser", info.tool() == ERASER);
        c = info.tool() == ERASER ? WHITE : INK;
        g.line(640, 123, 652, 108, c, 2.5f); g.line(652, 108, 663, 117, c, 2.5f);
        g.line(663, 117, 651, 131, c, 2.5f); g.line(651, 131, 640, 123, c, 2.5f);
        g.line(646, 115, 657, 124, c, 2.5f);
        circleButton(709, "@lasso", info.tool() == LASSO);
        c = info.tool() == LASSO ? WHITE : INK;
        for (int i = 0; i < 8; i++) g.arc(709, 116, 12, i * 45, 27, false, c, 2.5f);
        g.line(701, 125, 705, 134, c, 2.5f);
    }

    private void penMenu() {
        g.fill(MENU.x, MENU.y, MENU.w, MENU.h, 12, WHITE);
        g.stroke(MENU.x, MENU.y, MENU.w, MENU.h, 12, INK, 2);
        tap(MENU.x, MENU.y, MENU.w, MENU.h, "@nothing");
        float x = MENU.x + 8, w = MENU.w - 16;
        label("PEN STYLE · " + STYLES[info.penStyle()].toUpperCase(Locale.US), x + 8, 186);
        float cw = w / 6;
        for (int i = 0; i < 6; i++) {
            boolean on = i == info.penStyle();
            if (on) g.fill(x + i * cw + 2, 198, cw - 4, 100, 8, DARK);
            float cx = x + i * cw + cw / 2;
            float[] weight = {7, 4, 3, 1.5f, 3, 16};
            int ink = on ? WHITE : i == 4 ? MID : i == 5 ? HAIR : INK;
            if (i == 0) g.line(cx - 34, 252, cx + 34, 222, ink, weight[i]);
            else if (i == 4) for (int j = 0; j < 9; j++) g.line(cx - 36 + j * 8, 238, cx - 32 + j * 8, 236, ink, weight[i]);
            else g.line(cx - 36, 238, cx + 36, 238, ink, weight[i]);
            center(STYLES[i], cx, 285, 17, on ? WHITE : INK, Gfx.BOLD);
            tap(x + i * cw, 198, cw, 100, "@style:" + i);
        }
        g.line(MENU.x, 312, MENU.x + MENU.w, 312, HAIR, 1.5f);
        label("WIDTH · " + WIDTHS[info.penThick()].toUpperCase(Locale.US), x + 8, 343);
        cw = w / 5;
        for (int i = 0; i < 5; i++) {
            boolean on = i == info.penThick();
            if (on) g.fill(x + i * cw + 2, 355, cw - 4, 68, 8, DARK);
            g.line(x + i * cw + 36, 389, x + (i + 1) * cw - 36, 389, on ? WHITE : INK, 2 + i * 3.4f);
            tap(x + i * cw, 355, cw, 68, "@width:" + i);
        }
        g.line(MENU.x, 437, MENU.x + MENU.w, 437, HAIR, 1.5f);
        label("COLOUR · " + SHADES[info.penShade()].toUpperCase(Locale.US), x + 8, 468);
        cw = w / 8;
        for (int i = 0; i < 8; i++) {
            float cx = x + i * cw + cw / 2;
            g.disc(cx, 507, 21, SHADE_GRAY[i]);
            g.ring(cx, 507, 21, INK, 1.5f);
            if (i == info.penShade()) g.ring(cx, 507, 27, INK, 4);
            center(SHADES[i], cx, 556, 16, INK, 0);
            tap(x + i * cw, 478, cw, 88, "@shade:" + i);
        }
    }

    private void title(String mark, String title, String sub) {
        float x = L;
        if (mark != null) {
            text(mark, L, 131, 34, MID, Gfx.SERIF);
            x = L + g.textWidth(mark, 34, Gfx.SERIF) + 12;
        }
        float room = 440 - x;
        text(title, x, sub == null ? 127 : 116, fit(title, 25, Gfx.BOLD, room), INK, Gfx.BOLD);
        if (sub != null) text(sub, x, 144, fit(sub, 18, 0, room), MID, 0);
    }

    private float fit(String s, float size, int style, float room) {
        float w = g.textWidth(s, size, style);
        return w > room ? size * room / w : size;
    }

    private void moon(float cx, float cy, float r, int phase) {
        if (phase == 0) g.disc(cx, cy, r, INK);
        else if (phase == 2) g.ring(cx, cy, r, INK, 2);
        else {
            g.arc(cx, cy, r, phase == 1 ? -90 : 90, 180, true, INK, 1);
            g.ring(cx, cy, r, INK, 2);
        }
    }

    private void weatherIcon(int kind, float cx, float cy, float s, int c) {
        float w = Math.max(1.5f, s * 0.11f);
        if (kind == Wx.SUN) {
            g.ring(cx, cy, s * 0.42f, c, w);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4;
                float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
                g.line(cx + dx * s * 0.66f, cy + dy * s * 0.66f, cx + dx * s, cy + dy * s, c, w);
            }
        } else if (kind == Wx.SNOW) {
            for (int i = 0; i < 3; i++) {
                double a = Math.PI * i / 3;
                float dx = (float) Math.cos(a) * s * 0.9f, dy = (float) Math.sin(a) * s * 0.9f;
                g.line(cx - dx, cy - dy, cx + dx, cy + dy, c, w);
            }
        } else {
            float y = kind == Wx.RAIN ? cy - s * 0.2f : cy + s * 0.15f;
            g.arc(cx - s * 0.55f, y, s * 0.35f, 90, 180, false, c, w);
            g.arc(cx - s * 0.05f, y - s * 0.3f, s * 0.52f, 188, 165, false, c, w);
            g.arc(cx + s * 0.58f, y, s * 0.35f, 270, 180, false, c, w);
            g.line(cx - s * 0.55f, y + s * 0.35f, cx + s * 0.58f, y + s * 0.35f, c, w);
            if (kind == Wx.RAIN)
                for (int i = -1; i <= 1; i++)
                    g.line(cx + i * s * 0.4f, cy + s * 0.4f, cx + i * s * 0.4f - s * 0.18f, cy + s * 0.85f, c, w);
        }
    }

    // ---------- pages ----------
    private void page(String id) {
        chrome(id);
        String k = kind(id), a = arg(id);
        String[] p = a.split(":");
        int year = yearOf(id, info.today());
        switch (k) {
            case "home": home(); break;
            case "guide": guide(); break;
            case "settings": settings(); break;
            case "year": year(year); break;
            case "glance": glance(year, Integer.parseInt(p[1])); break;
            case "plan": plan(year); break;
            case "ahead": ahead(year); break;
            case "month": month(YearMonth.parse(a)); break;
            case "index": index(YearMonth.parse(a)); break;
            case "week": week(LocalDate.parse(a)); break;
            case "day": day(LocalDate.parse(a)); break;
            case "notes": notes(); break;
            case "memo": memo(Integer.parseInt(a)); break;
            case "life": life(year); break;
            case "my100": my100(year, Integer.parseInt(p[1])); break;
            case "good": good(year, Integer.parseInt(p[1])); break;
            case "habit": habit(); break;
            case "wellness": wellness(); break;
            case "reading": table("読書", "Reading", "Books of " + year + ".", new String[]{"TITLE", "AUTHOR", "DONE"}, new float[]{0, 470, 740}); break;
            case "watching": table("映画", "Watching", "Films and series of " + year + ".", new String[]{"TITLE", "WHERE", "RATING"}, new float[]{0, 470, 720}); break;
            case "contacts": table("住所", "Contacts " + a, "People to keep close.", new String[]{"NAME", "PHONE / EMAIL", "BIRTHDAY"}, new float[]{0, 300, 690}); break;
            case "review": review(year); break;
            case "mood": moodYear(year); break;
        }
        if (info.penMenu()) penMenu();
    }

    private void home() {
        String today = "day:" + clamp(info.today());
        controls(true); // for the name line
        center("日々", 439, 135, 26, MID, Gfx.SERIF);
        center("hibi", 439, 215, 78, INK, Gfx.BOLD);
        center("A page a day  ·  " + (info.sundayStart() ? "Sunday" : "Monday") + " start", 439, 262, 24, MID, Gfx.ITALIC | Gfx.SERIF);
        g.fill(399, 317, 80, 372, 5, 112);
        g.fill(404, 348, 70, 3, 0, WHITE);
        g.fill(404, 655, 70, 3, 0, WHITE);
        center("日", 439, 400, 30, WHITE, Gfx.SERIF);
        center("々", 439, 442, 30, WHITE, Gfx.SERIF);
        center("hibi", 439, 630, 24, WHITE, Gfx.BOLD);
        g.fill(L, 690, R - L, 6, 0, TINT);
        tap(380, 310, 118, 385, today);
        center("Tap the book for today, or a door below.", 439, 747, 20, MID, 0);
        YearMonth m = YearMonth.from(clamp(info.today()));
        String[][] doors = {
            {"Today", today}, {m.getMonth().getDisplayName(TextStyle.FULL, Locale.US) + " " + m.getYear(), "month:" + m},
            {"The year", "year:" + m.getYear()}, {"Year at a glance", "glance:" + m.getYear() + ":0"},
            {"Year plan", "plan:" + m.getYear()}, {(m.getYear() + 1) + " ahead", "ahead:" + (m.getYear() + 1)},
            {"Settings", "settings"}, {"How to use", "guide"}};
        for (int i = 0; i < doors.length; i++)
            tile(L + (i % 2) * 414, 770 + (i / 2) * 62, 408, 56, doors[i][0], doors[i][1]);
        text("Name", L, 1243, 20, MID, 0);
        rule(100, 440, 1243);
        write(95, 1190, 350, 65);
    }

    private void guide() {
        title("案内", "How to use", "Everything is one or two taps away.");
        controls(false);
        String[][] items = {
            {"Home and the year", "The tabs on the right open any month in one tap. The arrows at", "their ends step back or forward a year."},
            {"A page a day", "Top 3, meals, mood, weather, a dot grid and a line for the day.", "Tap a face to record your mood; Week opens the week."},
            {"A month, two ways", "Tap a date with a finger to open its page, or W for the week.", "The monthly index has a line for every day."},
            {"Pen writes, finger turns", "Write anywhere there is room. Tap with a finger to follow links,", "and swipe sideways to turn the page."},
            {"Weather", "Set your city once. Each day page then fills in the sky, high", "and low by itself whenever the tablet is on Wi-Fi."},
            {"Pen tools", "Tap the pen twice for style and colour. Slide the left edge to undo", "or redo. Double-tap with two fingers to hide or show the toolbar."}};
        float y = 200;
        for (int i = 0; i < items.length; i++, y += 130) {
            g.disc(47, y - 7, 19, TINT);
            center(String.valueOf(i + 1), 47, y, 19, INK, Gfx.BOLD);
            text(items[i][0], 84, y, 21, INK, Gfx.BOLD);
            text(items[i][1], 84, y + 33, 21, MID, 0);
            text(items[i][2], 84, y + 66, 21, MID, 0);
        }
        button(L, 1000, R - L, 60, "Settings", "settings", false);
    }

    private void settings() {
        title("設定", "Settings", "Week, weather and backup");
        controls(false);
        label("WEEK STARTS ON", L, 210);
        button(L, 230, 408, 68, "Monday", "@week:mon", !info.sundayStart());
        button(442, 230, 408, 68, "Sunday", "@week:sun", info.sundayStart());
        text("Month and week pages keep separate handwriting for each choice.", L, 335, 18, SOFT, 0);
        label("WEATHER CITY", L, 430);
        String city = info.city();
        text(city.isEmpty() ? "Not set yet" : city, L, 472, 28, INK, Gfx.BOLD);
        button(L, 505, R - L, 68, city.isEmpty() ? "Choose your city" : "Change city", "@city", false);
        label("TEMPERATURE", L, 640);
        button(L, 660, 408, 68, "Fahrenheit °F", "@unit:F", info.unit().equals("F"));
        button(442, 660, 408, 68, "Celsius °C", "@unit:C", info.unit().equals("C"));
        button(L, 770, R - L, 68, "Update weather now", "@refresh", false);
        text(info.status(), L, 880, 20, MID, 0);
        label("BACKUP", L, 940);
        String folder = info.backupFolder();
        text(folder.isEmpty() ? "No folder chosen" : folder, L, 982, fit(folder, 28, Gfx.BOLD, R - L), INK, Gfx.BOLD);
        if (folder.isEmpty()) button(L, 1010, R - L, 68, "Choose a folder, on the SD card for example", "@backup:choose", false);
        else {
            button(L, 1010, 270, 68, "Back up now", "@backup:now", false);
            button(304, 1010, 270, 68, "Restore", "@backup:restore", false);
            button(580, 1010, 270, 68, "Change folder", "@backup:choose", false);
        }
        text(info.backupStatus(), L, 1118, 20, MID, 0);
        text("Changed pages are copied when you leave hibi.", L, 1150, 18, SOFT, 0);
        text("Only the city you type and its coordinates are sent to the weather service (Open-Meteo.com).", L, 1230, 17, SOFT, 0);
    }

    private void year(int y) {
        title("一日", "hibi " + y, "A page for every day");
        controls(false);
        text("Each month opens with its calendar and a monthly index.", L, 210, 22, MID, 0);
        for (int i = 0; i < 14; i++) {
            String name = i == 0 ? "Year plan" : i == 13 ? "Notes" : Month.of(i).getDisplayName(TextStyle.FULL, Locale.US) + " " + y;
            String target = i == 0 ? "plan:" + y : i == 13 ? "notes" : "month:" + YearMonth.of(y, i);
            tile(L + (i % 2) * 414, 260 + (i / 2) * 86, 408, 80, name, target);
        }
        button(L, 980, 408, 60, "Year at a glance", "glance:" + y + ":0", false);
        if (yearOk(y + 1)) button(442, 980, 408, 60, (y + 1) + " ahead", "ahead:" + (y + 1), false);
    }

    private void miniMonth(YearMonth m, float x, float y, float cell, float row, float size) {
        for (int i = 0; i < 7; i++)
            center(weekday(i).getDisplayName(TextStyle.NARROW, Locale.US), x + i * cell + cell / 2, y, size, MID, Gfx.BOLD);
        int off = (int) (m.atDay(1).toEpochDay() - weekStart(m.atDay(1), info.sundayStart()).toEpochDay());
        for (int d = 1; d <= m.lengthOfMonth(); d++) {
            int n = off + d - 1;
            center(String.valueOf(d), x + (n % 7) * cell + cell / 2, y + (n / 7 + 1) * row, size, INK, 0);
        }
    }

    /** The weekday in column i of a calendar. */
    private DayOfWeek weekday(int i) { return (info.sundayStart() ? DayOfWeek.SUNDAY : DayOfWeek.MONDAY).plus(i); }

    private static boolean weekend(DayOfWeek d) { return d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY; }

    private void glance(int y, int half) {
        title(null, (half == 0 ? "January to June " : "July to December ") + y, "Tap a month to open it.");
        controls(false);
        for (int i = 0; i < 6; i++) {
            YearMonth m = YearMonth.of(y, half * 6 + i + 1);
            float x = L + (i % 2) * 427, top = 200 + (i / 2) * 320;
            text(m.getMonth().getDisplayName(TextStyle.FULL, Locale.US), x, top, 21, MID, Gfx.BOLD);
            miniMonth(m, x, top + 36, 56, 38, 19);
            tap(x, top - 25, 395, 300, "month:" + m);
        }
    }

    private void plan(int year) {
        title("年間", "Year plan " + year, "The big shapes, month by month.");
        controls(true);
        float y = 170, h = 77.5f;
        for (YearMonth m = YearMonth.of(year - 1, 11); !m.isAfter(YearMonth.of(year, 12)); m = m.plusMonths(1), y += h) {
            text(m.getMonth().getDisplayName(TextStyle.SHORT, Locale.US).toUpperCase(Locale.US), L, y + 30, 19, INK, Gfx.BOLD);
            text(String.valueOf(m.getYear()), L, y + 55, 15, SOFT, 0);
            if (yearOk(m.getYear())) tap(L, y, 70, h, "month:" + m);
            rule(100, R, y + h - 8);
        }
        write(100, 165, R - 100, 1095);
    }

    private void ahead(int year) {
        title("来年", year + " ahead", "For plans that reach further.");
        controls(true);
        float w = (R - L) / 3, h = 265;
        for (int i = 0; i < 12; i++) {
            float x = L + (i % 3) * w, y = 170 + (i / 3) * h;
            g.stroke(x + 3, y + 3, w - 6, h - 6, 6, HAIR, 1.5f);
            text(Month.of(i + 1).getDisplayName(TextStyle.FULL, Locale.US), x + 14, y + 32, 19, MID, Gfx.BOLD);
        }
        write(L, 165, R - L, 1095);
    }

    private static final String[] KANJI_MONTH = {"一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
    private static final String[] OLD_MONTH = {
        "睦月 Mutsuki, the month of affection", "如月 Kisaragi, the month of layered robes", "弥生 Yayoi, the month of new growth",
        "卯月 Uzuki, the month of deutzia", "皐月 Satsuki, the month of rice planting", "水無月 Minazuki, the month of water",
        "文月 Fumizuki, the month of letters", "葉月 Hazuki, the month of leaves", "長月 Nagatsuki, the month of long nights",
        "神無月 Kannazuki, the month of the gods", "霜月 Shimotsuki, the month of frost", "師走 Shiwasu, the month of running teachers"};

    private void month(YearMonth m) {
        title(KANJI_MONTH[m.getMonthValue() - 1], m.getMonth().getDisplayName(TextStyle.FULL, Locale.US) + " " + m.getYear(), OLD_MONTH[m.getMonthValue() - 1]);
        controls(true);
        float left = 109, cw = (R - left) / 7, top = 218;
        for (int i = 0; i < 7; i++)
            center(weekday(i).getDisplayName(TextStyle.SHORT, Locale.US).toUpperCase(Locale.US), left + i * cw + cw / 2, 202, 18, MID, Gfx.BOLD);
        LocalDate start = weekStart(m.atDay(1), info.sundayStart());
        int weeks = (int) ((weekStart(m.atEndOfMonth(), info.sundayStart()).toEpochDay() - start.toEpochDay()) / 7) + 1;
        float rh = 420f / weeks;
        for (int i = 0; i < 7; i++) if (weekend(weekday(i))) g.fill(left + i * cw, top, cw, weeks * rh, 0, TINT);
        for (int w = 0; w < weeks; w++) {
            LocalDate first = start.plusWeeks(w);
            float y = top + w * rh;
            g.fill(L, y + 3, 74, rh - 6, 5, TINT);
            center("W" + weekNumber(first), L + 37, y + rh / 2 + 7, 18, MID, Gfx.BOLD);
            tap(L, y, 78, rh, "week:" + first);
            for (int i = 0; i < 7; i++) {
                LocalDate d = first.plusDays(i);
                if (!YearMonth.from(d).equals(m)) continue;
                float x = left + i * cw;
                boolean today = d.equals(info.today());
                if (today) g.fill(x + 3, y + 4, 34, 26, 5, DARK);
                text(String.valueOf(d.getDayOfMonth()), x + 9, y + 24, 18, today ? WHITE : INK, Gfx.BOLD);
                int phase = Astro.moonPhase(d, info.zone());
                if (phase >= 0) moon(x + cw - 19, y + 18, 9, phase);
                tap(x, y, cw, rh, "day:" + d);
            }
        }
        for (int w = 0; w <= weeks; w++) g.line(left, top + w * rh, R, top + w * rh, RULE, 1.3f);
        for (int i = 0; i <= 7; i++) g.line(left + i * cw, top, left + i * cw, top + weeks * rh, RULE, 1.3f);
        button(L, 648, R - L, 57, "Monthly index: a line for every day", "index:" + m, false);
        label("THIS MONTH: PLANS, HOPES, THE SHAPE OF THE WEEKS", L, 733);
        for (int i = 0; i < 10; i++) rule(L, R, 767 + i * 48.2f);
        write(left, top, R - left, weeks * rh);
        write(L, 745, R - L, 468);
        moodStrip(m.atDay(1), m.lengthOfMonth(), m.getYear());
    }

    private void index(YearMonth m) {
        title(null, m.getMonth().getDisplayName(TextStyle.FULL, Locale.US) + " " + m.getYear() + " · Index", "One line a day for the big things.");
        controls(true);
        for (int d = 1; d <= m.lengthOfMonth(); d++) {
            LocalDate date = m.atDay(d);
            float x = d <= 16 ? L : 455, y = 217 + ((d - 1) % 16) * 48.2f;
            boolean weekend = date.getDayOfWeek().getValue() > 5;
            String s = String.format(Locale.US, "%02d %s", d, date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.US).substring(0, 2));
            text(s, x + 8, y, 19, weekend ? MID : INK, Gfx.BOLD);
            rule(x, x + 395, y + 10);
            tap(x, y - 30, 82, 44, "day:" + date);
        }
        write(110, 185, 313, 795);
        write(537, 185, 313, 795);
    }

    private void week(LocalDate mon) { // mon is the first day of the week, Monday or Sunday
        LocalDate sun = mon.plusDays(6);
        String range = shortDate(mon) + " to " + (mon.getMonth() == sun.getMonth() ? String.valueOf(sun.getDayOfMonth()) : shortDate(sun));
        range += mon.getYear() == sun.getYear() ? ", " + sun.getYear() : ", " + mon.getYear() + " to " + sun.getYear();
        title(null, "Week " + weekNumber(mon), range);
        controls(true);
        float left = 62, cw = (R - left) / 7, top = 232, rh = 48.1f;
        for (int i = 0; i < 7; i++) if (weekend(mon.plusDays(i).getDayOfWeek())) g.fill(left + i * cw, 174, cw, top - 174 + 17 * rh, 0, TINT);
        for (int i = 0; i < 7; i++) {
            LocalDate d = mon.plusDays(i);
            float x = left + i * cw;
            center(d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.US).substring(0, 2).toUpperCase(Locale.US), x + cw / 2, 198, 18, MID, Gfx.BOLD);
            center(String.valueOf(d.getDayOfMonth()), x + cw / 2, 222, 18, inRange(d) ? INK : SOFT, Gfx.BOLD);
            if (inRange(d)) tap(x, 174, cw, top - 174, "day:" + d);
        }
        for (int h = 0; h <= 17; h++) {
            float y = top + h * rh;
            g.line(L, y, R, y, RULE, 1.5f);
            if (h < 17) g.text(String.valueOf(h + 7), left - 6, y + 21, 17, MID, 0, Gfx.RIGHT);
        }
        for (int i = 0; i < 7; i++) g.line(left + i * cw, 174, left + i * cw, top + 17 * rh, HAIR, 1.5f);
        label("THIS WEEK’S TOP 3", L, 1074);
        label("NOTES", 455, 1074);
        for (int i = 0; i < 3; i++) {
            float y = 1110 + i * 48;
            g.stroke(L, y - 30, 21, 21, 3, MID, 1.5f);
            rule(L, 423, y);
            rule(455, R, y);
        }
        write(left, top, R - left, 17 * rh);
        write(L, 1052, R - L, 165);
        moodStrip(mon, 7, clamp(mon.plusDays(3)).getYear());
    }

    private static String shortDate(LocalDate d) { return d.getMonth().getDisplayName(TextStyle.SHORT, Locale.US) + " " + d.getDayOfMonth(); }

    private static final String[] DIGITS = {"", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
    private static String kanjiNumber(int n) { return (n >= 20 ? DIGITS[n / 10] : "") + (n >= 10 ? "十" : "") + DIGITS[n % 10]; }
    private static final String[] YOUBI = {"月曜日", "火曜日", "水曜日", "木曜日", "金曜日", "土曜日", "日曜日"};

    private void day(LocalDate d) {
        controls(true);
        String num = String.valueOf(d.getDayOfMonth());
        text(num, L - 2, 196, 58, INK, Gfx.BOLD);
        float x = L + g.textWidth(num, 58, Gfx.BOLD) + 10;
        text(d.getMonth().getDisplayName(TextStyle.FULL, Locale.US) + " " + d.getYear(), x, 178, 22, DARK, Gfx.BOLD);
        text(kanjiNumber(d.getMonthValue()) + "月" + kanjiNumber(d.getDayOfMonth()) + "日", x, 208, 20, MID, Gfx.SERIF);
        String wd = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.US);
        text(wd, x, 241, 20, INK, Gfx.BOLD);
        text(YOUBI[d.getDayOfWeek().getValue() - 1], x + g.textWidth(wd, 20, Gfx.BOLD) + 8, 241, 20, INK, Gfx.SERIF);

        Wx wx = info.weather(d);
        if (wx != null) {
            weatherIcon(wx.kind(), 316, 180, 22, INK);
            text(wx.hi + "°", 348, 186, 26, INK, Gfx.BOLD);
            text(wx.lo + "°", 348 + g.textWidth(wx.hi + "°", 26, Gfx.BOLD) + 10, 186, 22, MID, 0);
            text(wx.words(), 294, 218, 18, INK, 0);
            String city = wx.place;
            int comma = city.indexOf(',');
            if (comma > 0) city = city.substring(0, comma);
            if (d.isAfter(info.today())) city = "Forecast · " + city;
            while (city.length() > 1 && g.textWidth(city, 16, 0) > 170) city = city.substring(0, city.length() - 1);
            text(city, 294, 241, 16, MID, 0);
            tap(285, 156, 185, 95, "settings");
        } else if (info.city().isEmpty()) {
            text("Tap to set your", 300, 196, 18, SOFT, 0);
            text("city for weather", 300, 220, 18, SOFT, 0);
            tap(285, 156, 185, 95, "settings");
        }

        String[] season = Astro.season(d);
        g.fill(472, 156, R - 472, 95, 6, TINT);
        text(season[0], 488, 184, 21, DARK, Gfx.SERIF);
        float ew = g.textWidth(season[1], 19, 0), es = ew > 345 ? 19 * 345 / ew : 19;
        text(season[1], 488, 211, es, INK, 0);
        text(season[2], 488, 237, 18, MID, Gfx.SERIF);
        int phase = Astro.moonPhase(d, info.zone());
        if (phase >= 0) moon(820, 225, 13, phase);

        button(L, 261, 408, 56, "一日", null, true);
        button(442, 261, 408, 56, "Week", "week:" + weekStart(d, info.sundayStart()), false);

        label("TOP 3 TODAY", L, 343);
        for (int i = 0; i < 3; i++) {
            float y = 378 + i * 48;
            g.stroke(L, y - 29, 21, 21, 3, MID, 1.5f);
            rule(L, R, y);
        }
        label("BREAKFAST", L, 499);
        label("LUNCH", 313, 499);
        label("DINNER", 597, 499);
        rule(L, 280, 553); rule(313, 565, 553); rule(597, R, 553);

        g.stroke(L, 562, R - L, 57, 8, MID, 1.5f);
        label("MOOD", 40, 597);
        int mood = info.mood(d);
        for (int i = 0; i < 5; i++) {
            float cx = 148 + i * 62.5f;
            face(cx, 591, 19, i, mood == i);
            tap(cx - 31, 563, 62, 55, "@mood:" + d + ":" + i);
        }
        g.line(439, 572, 439, 610, HAIR, 1.5f);
        label("WEATHER", 452, 597);
        float[] ix = {600, 668, 737, 806};
        for (int i = 0; i < 4; i++) {
            boolean on = wx != null && wx.kind() == i;
            if (on) g.disc(ix[i], 591, 22, DARK);
            weatherIcon(i, ix[i], 591, 14, on ? WHITE : MID);
        }

        for (int r = 0; r < 15; r++)
            for (int c = 0; c < 21; c++) g.disc(38 + c * 40, 634 + r * 40, 1.6f, 110);
        text("“", L, 1240, 26, MID, Gfx.SERIF);
        text(Daily.line(d), L + 25, 1236, 19, MID, Gfx.ITALIC);

        write(L, 320, R - L, 242);
        write(L, 619, R - L, 596);
    }

    private void notes() {
        title("メモ", "Memo index", "16 grid pages. Tap a box to open.");
        controls(true);
        float w = (R - L) / 4, h = 269;
        for (int i = 0; i < 16; i++) {
            float x = L + (i % 4) * w, y = 174 + (i / 4) * h;
            g.stroke(x + 2, y + 2, w - 4, h - 4, 6, MID, 1.3f);
            text(String.format(Locale.US, "%02d", i + 1), x + 13, y + 27, 18, MID, Gfx.BOLD);
            g.line(x + 12, y + h - 15, x + w - 12, y + h - 15, HAIR, 1.5f);
            tap(x, y, w, h, "memo:" + (i + 1)); // a finger anywhere; the pen on the number, as it writes below
            write(x + 6, y + 46, w - 12, h - 52);
        }
    }

    private void memo(int n) {
        title(null, "Memo " + String.format(Locale.US, "%02d", n), null);
        controls(true);
        label("TITLE", L, 173);
        rule(100, R, 175);
        float left = 36, cell = 29.85f, top = 195;
        for (int i = 0; i <= 27; i++) g.line(left + i * cell, top, left + i * cell, top + 35 * cell, HAIR, 1.2f);
        for (int i = 0; i <= 35; i++) g.line(left, top + i * cell, left + 27 * cell, top + i * cell, HAIR, 1.2f);
        write(L, 150, R - L, 1105);
    }

    // ---------- mood ----------

    /** A face from very low (0) to very high (4); the chosen one is filled in. */
    private void face(float cx, float cy, float r, int level, boolean on) {
        if (on) g.disc(cx, cy, r, DARK); else g.ring(cx, cy, r, MID, 1.5f);
        int c = on ? WHITE : INK;
        float w = Math.max(1.6f, r * 0.11f);
        g.disc(cx - r * 0.35f, cy - r * 0.27f, r * 0.12f, c);
        g.disc(cx + r * 0.35f, cy - r * 0.27f, r * 0.12f, c);
        if (level == 0) g.arc(cx, cy + r * 0.72f, r * 0.48f, 205, 130, false, c, w);
        else if (level == 1) g.arc(cx, cy + r * 1.15f, r * 0.85f, 244, 52, false, c, w);
        else if (level == 2) g.line(cx - r * 0.4f, cy + r * 0.38f, cx + r * 0.4f, cy + r * 0.38f, c, w);
        else if (level == 3) g.arc(cx, cy - r * 0.4f, r * 0.85f, 64, 52, false, c, w);
        else {
            g.arc(cx, cy + r * 0.14f, r * 0.52f, 0, 180, false, c, w);
            g.line(cx - r * 0.52f, cy + r * 0.14f, cx + r * 0.52f, cy + r * 0.14f, c, w);
        }
    }

    private int[] moodCounts(LocalDate from, int days) {
        int[] n = new int[5];
        for (int i = 0; i < days; i++) {
            int mood = info.mood(from.plusDays(i));
            if (mood >= 0) n[mood]++;
        }
        return n;
    }

    /** The week's or month's tally along the foot of its page; a tap opens the year's. */
    private void moodStrip(LocalDate from, int days, int year) {
        int[] n = moodCounts(from, days);
        label("MOOD", L, 1247);
        for (int i = 0; i < 5; i++) {
            float x = 150 + i * 120;
            face(x, 1241, 16, i, false);
            text(String.valueOf(n[i]), x + 28, 1249, 22, n[i] > 0 ? INK : SOFT, Gfx.BOLD);
        }
        g.text("Year ›", R, 1248, 19, MID, 0, Gfx.RIGHT);
        tap(L, 1218, R - L, 46, "mood:" + year);
    }

    private void moodYear(int year) {
        title("気分", "Mood " + year, "Tap a face on a day page.");
        controls(false);
        for (int i = 0; i < 5; i++) face(300 + i * 115, 205, 21, i, false);
        g.text("DAYS", R, 212, 18, MID, Gfx.BOLD, Gfx.RIGHT);
        float y = 252;
        for (int month = 1; month <= 12; month++, y += 58) {
            YearMonth m = YearMonth.of(year, month);
            moodRow(m.getMonth().getDisplayName(TextStyle.FULL, Locale.US), moodCounts(m.atDay(1), m.lengthOfMonth()), y);
            tap(L, y, R - L, 58, "month:" + m);
        }
        g.line(L, y + 6, R, y + 6, INK, 2);
        moodRow("Year " + year, moodCounts(LocalDate.of(year, 1, 1), LocalDate.of(year, 1, 1).lengthOfYear()), y + 14);
        moodRow("All years", info.moodTotals(), y + 72);
    }

    private void moodRow(String name, int[] n, float y) {
        text(name, L, y + 37, 21, INK, Gfx.BOLD);
        int total = 0;
        for (int i = 0; i < 5; i++) {
            total += n[i];
            center(n[i] > 0 ? String.valueOf(n[i]) : "·", 300 + i * 115, y + 37, 22, n[i] > 0 ? INK : SOFT, 0);
        }
        g.text(String.valueOf(total), R, y + 37, 21, MID, Gfx.BOLD, Gfx.RIGHT);
        g.line(L, y + 56, R, y + 56, HAIR, 1.2f);
    }

    private void life(int year) {
        title("人生", "Life pages " + year, "Lists and trackers for the year.");
        controls(false);
        float w = (R - L - 10) / 3;
        for (int i = 0; i < LIFE.length; i++)
            tile(L + (i % 3) * (w + 5), 220 + (i / 3) * 93, w, 87, LIFE_NAMES[i], lifeId(i, year));
    }

    private void my100(int year, int p) {
        title("願い", "My 100 · " + year, "A hundred wishes · page " + p + " of 3.");
        controls(true);
        int first = (p - 1) * 44 + 1, last = Math.min(100, first + 43);
        for (int n = first; n <= last; n++) {
            int i = n - first;
            float x = i < 22 ? L : 455, y = 214 + (i % 22) * 48;
            text(String.valueOf(n), x, y, 19, MID, 0);
            rule(x, x + 395, y + 8);
        }
        write(L, 170, R - L, 1085);
    }

    private void good(int year, int p) {
        title("感謝", "Good things " + p, "Small good things of " + year + ".");
        controls(true);
        for (int i = 0; i < 22; i++) {
            float y = 222 + i * 48;
            g.disc(L + 8, y - 12, 4, SOFT);
            rule(L, R, y);
        }
        write(L, 170, R - L, 1085);
    }

    private void habit() {
        title("六六", "66-Day habit builder", "Day 21 feels possible, day 66 like you.");
        controls(true);
        label("THE HABIT, AND WHY IT MATTERS", L, 192);
        rule(L, R, 228); rule(L, R, 276);
        for (int i = 0; i < 66; i++) {
            float cx = 64 + (i % 11) * 74.8f, cy = 332 + (i / 11) * 75;
            boolean mark = i == 20 || i == 65;
            if (mark) g.disc(cx, cy, 28, TINT);
            g.ring(cx, cy, 28, mark ? INK : MID, mark ? 2 : 1.3f);
            center(String.valueOf(i + 1), cx, cy + 7, 18, MID, 0);
        }
        label("WHAT HELPED, WHAT GOT IN THE WAY", L, 785);
        for (int i = 0; i < 9; i++) rule(L, R, 821 + i * 48.2f);
        write(L, 195, R - L, 1060);
    }

    private void wellness() {
        title("健康", "Wellness", "Mark the days. Name your own rows.");
        controls(true);
        label("HABIT", L, 200);
        float left = 200, cw = (R - left) / 31;
        for (int d = 1; d <= 31; d++) center(String.valueOf(d), left + (d - 0.5f) * cw, 200, 12, MID, Gfx.BOLD);
        for (int r = 0; r <= 20; r++) g.line(L, 212 + r * 50, R, 212 + r * 50, RULE, 1.3f);
        for (int d = 0; d <= 31; d++) g.line(left + d * cw, 212, left + d * cw, 1212, HAIR, 1);
        write(L, 212, R - L, 1045);
    }

    private void table(String mark, String name, String sub, String[] heads, float[] at) {
        title(mark, name, sub);
        controls(true);
        for (int i = 0; i < heads.length; i++) {
            label(heads[i], L + at[i] + (i > 0 ? 10 : 0), 196);
            if (i > 0) g.line(L + at[i], 176, L + at[i], 1220, HAIR, 1.5f);
        }
        for (int i = 0; i <= 21; i++) rule(L, R, 212 + i * 48);
        write(L, 212, R - L, 1045);
    }

    private void review(int year) {
        title("一年", year + " review", "Look back before you turn the page.");
        controls(true);
        String[] q = {"THE BEST DAY, AND WHY", "SOMETHING I LEARNED", "PEOPLE I AM GRATEFUL FOR", "WHAT I WILL LEAVE BEHIND", "ONE WISH FOR NEXT YEAR"};
        for (int i = 0; i < q.length; i++) {
            float y = 205 + i * 212;
            label(q[i], L, y);
            for (int j = 1; j <= 3; j++) rule(L, R, y + j * 52);
        }
        write(L, 170, R - L, 1085);
    }
}
