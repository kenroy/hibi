import com.hibi.*;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Renders pages to PNG on the computer and checks dates, seasons, moon phases and page links. */
public class Preview {
    static class Awt implements Gfx {
        final Graphics2D g;
        Awt(Graphics2D g) { this.g = g; }
        void c(int v) { g.setColor(new Color(v, v, v)); }
        void w(float w) { g.setStroke(new BasicStroke(w)); }
        public void fill(float x, float y, float w, float h, float r, int v) { c(v); g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2)); }
        public void stroke(float x, float y, float w, float h, float r, int v, float lw) { c(v); w(lw); g.draw(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2)); }
        public void line(float a, float b, float d, float e, int v, float lw) { c(v); w(lw); g.draw(new Line2D.Float(a, b, d, e)); }
        public void disc(float x, float y, float r, int v) { c(v); g.fill(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)); }
        public void ring(float x, float y, float r, int v, float lw) { c(v); w(lw); g.draw(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)); }
        public void arc(float x, float y, float r, float s, float sw, boolean f, int v, float lw) {
            c(v); w(lw); Arc2D a = new Arc2D.Float(x - r, y - r, 2 * r, 2 * r, -s, -sw, f ? Arc2D.CHORD : Arc2D.OPEN);
            if (f) g.fill(a); else g.draw(a);
        }
        Font font(float size, int st) {
            Font f = new Font((st & SERIF) != 0 ? "Serif" : "SansSerif", ((st & BOLD) != 0 ? Font.BOLD : 0) | ((st & ITALIC) != 0 ? Font.ITALIC : 0), 1).deriveFont(size);
            return (st & SPACED) != 0 ? f.deriveFont(Map.of(TextAttribute.TRACKING, 0.06f)) : f;
        }
        public float textWidth(String s, float size, int st) { return (float) font(size, st).getStringBounds(s, g.getFontRenderContext()).getWidth(); }
        public void text(String s, float x, float y, float size, int v, int st, int al) {
            c(v); g.setFont(font(size, st)); float wd = textWidth(s, size, st);
            g.drawString(s, al == CENTER ? x - wd / 2 : al == RIGHT ? x - wd : x, y);
        }
    }

    static final LocalDate TODAY = LocalDate.of(2027, 1, 8);
    static boolean sunday, menu;
    static final Pages.Info INFO = new Pages.Info() {
        public LocalDate today() { return TODAY; }
        public Wx weather(LocalDate d) { return d.isAfter(TODAY.plusDays(15)) ? null : new Wx(d.getDayOfMonth() % 2 == 0 ? 63 : 2, 45, 31, "Sample City"); }
        public String city() { return "Sample City, Somewhere"; }
        public java.time.ZoneId zone() { return java.time.ZoneId.of("Asia/Tokyo"); }
        public String backupFolder() { return "SD card / hibi"; }
        public String backupStatus() { return "Not backed up yet."; }
        public int mood(LocalDate d) { return d.getDayOfMonth() % 7 < 5 ? d.getDayOfMonth() % 7 : -1; }
        public int[] moodTotals() { return new int[]{12, 30, 88, 140, 41}; }
        public String unit() { return "F"; }
        public String status() { return "Updated just now."; }
        public int tool() { return Pages.PEN; }
        public boolean penMenu() { return menu; }
        public int penStyle() { return 1; }
        public int penThick() { return 2; }
        public int penShade() { return 0; }
        public boolean sundayStart() { return sunday; }
        public boolean toolbar() { return true; }
    };

    static Pages.Layout render(String id, File dir) throws Exception {
        BufferedImage im = new BufferedImage(1404, 1872, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setColor(Color.WHITE); g.fillRect(0, 0, 1404, 1872);
        g.scale(1404 / 952.0, 1404 / 952.0);
        Pages.Layout l = Pages.draw(new Awt(g), INFO, id);
        g.dispose();
        if (dir != null) ImageIO.write(im, "png", new File(dir, id.replace(':', '_') + ".png"));
        return l;
    }

    static int failures = 0;
    static void check(boolean ok, String what) { if (!ok) { failures++; System.out.println("FAIL " + what); } }

    public static void main(String[] args) throws Exception {
        java.time.ZoneId japan = java.time.ZoneId.of("Asia/Tokyo"), toronto = java.time.ZoneId.of("America/Toronto");
        // The December 2026 full moon is on the 24th in Japan and the evening of the 23rd in Toronto.
        check(Astro.moonPhase(LocalDate.of(2026, 12, 24), japan) == 2, "full moon in Japan");
        check(Astro.moonPhase(LocalDate.of(2026, 12, 23), toronto) == 2, "full moon in Toronto");
        check(Astro.moonPhase(LocalDate.of(2026, 12, 24), toronto) == -1, "one full moon in Toronto");
        // Values printed in the reference January 2027 planner.
        String[] ko = {"雪下出麦", "芹乃栄", "水泉動", "雉始雊", "款冬華", "水沢腹堅", "鶏始乳"};
        int[] from = {1, 5, 10, 15, 20, 25, 30};
        for (int day = 1; day <= 31; day++) {
            LocalDate d = LocalDate.of(2027, 1, day);
            int i = 0; while (i + 1 < from.length && day >= from[i + 1]) i++;
            check(Astro.season(d)[0].equals(ko[i]), "season " + d + " got " + Astro.season(d)[0]);
            int want = day == 8 ? 0 : day == 16 ? 1 : day == 22 ? 2 : day == 29 ? 3 : -1;
            check(Astro.moonPhase(d, japan) == want, "moon " + d + " got " + Astro.moonPhase(d, japan));
        }
        // Follow every link from the cover (within 2026-2028), with each week start.
        for (boolean sun : new boolean[]{false, true}) {
            sunday = sun;
            Set<String> seen = new LinkedHashSet<>(); Deque<String> todo = new ArrayDeque<>(List.of("home"));
            while (!todo.isEmpty()) {
                String id = todo.pop();
                if (!id.matches("[a-z0-9]+(:(202[678])(-.*|:.*)?|:\\d{1,2})?") || !seen.add(id)) continue;
                Pages.Layout l = render(id, null);
                for (Pages.Box b : l.taps) if (!b.target.startsWith("@")) todo.add(b.target);
                todo.add(Pages.neighbor(id, 1, TODAY)); todo.add(Pages.neighbor(id, -1, TODAY));
            }
            for (LocalDate d = LocalDate.of(2026, 1, 1); d.getYear() < 2029; d = d.plusDays(1)) {
                check(seen.contains("day:" + d), "unreachable " + d);
                check(seen.contains("week:" + Pages.weekStart(d, sun)) || d.getYear() != 2027, "unreachable week of " + d);
            }
            System.out.println(seen.size() + " pages reachable, " + (sun ? "Sunday" : "Monday") + " start");
        }
        for (int y : new int[]{2000, 2099}) for (String id : new String[]{"month:" + y + "-01", "month:" + y + "-12", "year:" + y, "plan:" + y, "day:" + y + "-01-01", "day:" + y + "-12-31"}) {
            for (Pages.Box b : render(id, null).taps) if (!b.target.startsWith("@")) render(b.target, null);
            render(Pages.neighbor(id, 1, TODAY), null); render(Pages.neighbor(id, -1, TODAY), null);
        }
        System.out.println(failures + " failures");
        File dir = new File(args[0]); dir.mkdirs();
        sunday = false;
        for (String id : new String[]{"home", "day:2027-01-08", "month:2027-01", "week:2026-12-28", "glance:2027:0", "settings", "guide", "year:2027", "index:2027-01", "life:2027", "plan:2027", "mood:2027"})
            render(id, dir);
        sunday = true;
        render("month:2027-09", dir);
        sunday = false; menu = true;
        render("day:2027-01-09", dir);
        System.exit(failures == 0 ? 0 : 1);
    }
}
