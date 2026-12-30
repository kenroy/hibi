package com.hibi;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Copies the handwriting and weather history into a folder the person picks (the SD card, say), and brings
 * them back. Only pages that changed are copied. A copy this install didn't write is never overwritten:
 * it is renamed aside first.
 */
final class Backup {
    private static final String FOLDER = "hibi-backup", WEATHER = "weather.json", MOOD = "mood.json", PART = ".part", OLD = ".old-";

    interface Count { void got(int n); }

    private final Context context;
    private final SharedPreferences prefs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable changed;

    Backup(Context c, Runnable changed) {
        context = c.getApplicationContext();
        prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE);
        this.changed = changed;
    }

    boolean chosen() { return prefs.contains("tree"); }
    String status() { return prefs.getString("status", chosen() ? "Not backed up yet." : "No folder chosen."); }

    /** The chosen folder in words, e.g. "SD card / Documents". */
    String folder() {
        if (!chosen()) return "";
        String[] id = DocumentsContract.getTreeDocumentId(tree()).split(":", 2);
        String where = id[0].equals("primary") ? "Tablet" : "SD card";
        String path = id.length > 1 ? id[1] : "";
        return path.isEmpty() ? where : where + " / " + path;
    }

    private Uri tree() { return Uri.parse(prefs.getString("tree", "")); }
    private File inkDir() { File d = new File(context.getFilesDir(), "ink"); d.mkdirs(); return d; }

    void choose(Uri tree) {
        context.getContentResolver().takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        prefs.edit().clear().putString("tree", tree.toString()).apply(); // a new folder knows nothing yet
        changed.run();
    }

    /** How many pages the folder holds that this install didn't put there. */
    void countUnknown(final Count then) {
        worker.execute(new Runnable() { public void run() {
            int n = 0;
            try {
                for (String name : list(folderId()).keySet())
                    if (name.endsWith(".png") && !name.contains(OLD) && !prefs.contains("f:" + name)
                            && !new File(inkDir(), name).exists()) n++;
            } catch (Exception e) { Log.w("Hibi", "backup folder unreadable: " + e); }
            final int count = n;
            ui.post(new Runnable() { public void run() { then.got(count); } });
        } });
    }

    void backUp() {
        if (!chosen()) return;
        worker.execute(new Runnable() { public void run() {
            try {
                String dir = folderId();
                Map<String, String> there = list(dir);
                int copied = 0;
                File[] pages = inkDir().listFiles();
                if (pages != null) for (File f : pages) {
                    String name = f.getName();
                    if (!name.endsWith(".png")) continue;
                    String stamp = f.lastModified() + ":" + f.length(), key = "f:" + name;
                    boolean known = prefs.contains(key);
                    if (stamp.equals(prefs.getString(key, "")) && there.containsKey(name)) continue;
                    byte[] bytes = read(new FileInputStream(f));
                    if (put(dir, there, name, bytes, known)) copied++;
                    prefs.edit().putString(key, stamp).apply();
                }
                String days = context.getSharedPreferences("weather", Context.MODE_PRIVATE).getString("days", "{}");
                if (!days.equals("{}")) {
                    put(dir, there, WEATHER, days.getBytes("UTF-8"), prefs.contains("f:" + WEATHER));
                    prefs.edit().putString("f:" + WEATHER, "1").apply();
                }
                JSONObject moods = new JSONObject(context.getSharedPreferences("mood", Context.MODE_PRIVATE).getAll());
                if (moods.length() > 0 || there.containsKey(MOOD)) {
                    put(dir, there, MOOD, moods.toString().getBytes("UTF-8"), prefs.contains("f:" + MOOD));
                    prefs.edit().putString("f:" + MOOD, "1").apply();
                }
                Log.i("Hibi", "backup copied " + copied + " pages");
                finish("Backed up " + now() + (copied == 0 ? ". Nothing had changed." : ". " + pages(copied) + " copied."));
            } catch (Exception e) {
                Log.w("Hibi", "backup failed: " + e);
                finish("Backup failed " + now() + ". Is the card in?");
            }
        } });
    }

    /** Bring every page in the folder onto the tablet, replacing the tablet's copy of the same page. */
    void restore(final Runnable done) {
        worker.execute(new Runnable() { public void run() {
            try {
                Map<String, String> there = list(folderId());
                // A copy interrupted after the old one was removed survives under its temporary name.
                for (String name : there.keySet().toArray(new String[0]))
                    if (name.endsWith(PART) && !there.containsKey(name.substring(0, name.length() - PART.length())))
                        there.put(name.substring(0, name.length() - PART.length()), there.get(name));
                int restored = 0;
                for (Map.Entry<String, String> e : there.entrySet()) {
                    String name = e.getKey();
                    if (!name.endsWith(".png") || name.contains(OLD) || name.contains("/")) continue;
                    byte[] bytes = read(e.getValue());
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
                    if (o.outWidth <= 0) continue; // not a picture we can read
                    File f = new File(inkDir(), name), tmp = new File(inkDir(), name + ".tmp");
                    FileOutputStream out = new FileOutputStream(tmp);
                    out.write(bytes);
                    out.getFD().sync();
                    out.close();
                    if (!tmp.renameTo(f)) throw new Exception("rename failed for " + name);
                    prefs.edit().putString("f:" + name, f.lastModified() + ":" + f.length()).apply();
                    restored++;
                }
                if (there.containsKey(WEATHER)) restoreWeather(new String(read(there.get(WEATHER)), "UTF-8"));
                if (there.containsKey(MOOD)) restoreMoods(new String(read(there.get(MOOD)), "UTF-8"));
                Log.i("Hibi", "restore brought back " + restored + " pages");
                finish("Restored " + pages(restored) + " " + now() + ".");
            } catch (Exception e) {
                Log.w("Hibi", "restore failed: " + e);
                finish("Restore failed " + now() + ". Is the card in?");
            }
            ui.post(done);
        } });
    }

    /** Add the saved moods for days the tablet has none for. */
    private void restoreMoods(String json) throws Exception {
        SharedPreferences m = context.getSharedPreferences("mood", Context.MODE_PRIVATE);
        SharedPreferences.Editor edit = m.edit();
        JSONObject saved = new JSONObject(json);
        for (java.util.Iterator<String> i = saved.keys(); i.hasNext(); ) {
            String day = i.next();
            if (!m.contains(day)) edit.putInt(day, saved.getInt(day));
        }
        edit.apply();
        prefs.edit().putString("f:" + MOOD, "1").apply();
    }

    /** Add the saved days the tablet doesn't have. */
    private void restoreWeather(String json) throws Exception {
        SharedPreferences w = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        JSONObject days = new JSONObject(w.getString("days", "{}")), saved = new JSONObject(json);
        for (java.util.Iterator<String> i = saved.keys(); i.hasNext(); ) {
            String d = i.next();
            JSONObject mine = days.optJSONObject(d);
            if (mine == null || !mine.optBoolean("f")) days.put(d, saved.getJSONObject(d));
        }
        w.edit().putString("days", days.toString()).apply();
        prefs.edit().putString("f:" + WEATHER, "1").apply();
    }

    private void finish(String status) {
        prefs.edit().putString("status", status).apply();
        ui.post(changed);
    }

    private static String now() { return new SimpleDateFormat("MMM d 'at' h:mm a", Locale.US).format(new Date()); }
    private static String pages(int n) { return n == 1 ? "1 page" : n + " pages"; }

    // ---------- the folder ----------

    private ContentResolver resolver() { return context.getContentResolver(); }
    private Uri uri(String docId) { return DocumentsContract.buildDocumentUriUsingTree(tree(), docId); }

    /** The hibi-backup folder inside the chosen one (or the chosen one, if that is it), made if needed. */
    private String folderId() throws Exception {
        String root = DocumentsContract.getTreeDocumentId(tree());
        if (root.endsWith("/" + FOLDER) || root.endsWith(":" + FOLDER)) return root;
        String id = list(root).get(FOLDER);
        if (id != null) return id;
        Uri made = DocumentsContract.createDocument(resolver(), uri(root), Document.MIME_TYPE_DIR, FOLDER);
        if (made == null) throw new Exception("could not make the folder");
        return DocumentsContract.getDocumentId(made);
    }

    private Map<String, String> list(String dirId) throws Exception {
        Map<String, String> out = new HashMap<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree(), dirId);
        try (Cursor c = resolver().query(children, new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c == null) throw new Exception("folder not available");
            while (c.moveToNext()) out.put(c.getString(1), c.getString(0));
        }
        return out;
    }

    /** Write a file in full under a temporary name, then swap it in. Returns false if it was already there. */
    private boolean put(String dir, Map<String, String> there, String name, byte[] bytes, boolean ours) throws Exception {
        String old = there.get(name);
        if (old != null && !ours) {
            if (Arrays.equals(read(old), bytes)) return false;
            int dot = name.lastIndexOf('.');
            String aside = name.substring(0, dot) + OLD + System.currentTimeMillis() + name.substring(dot);
            if (DocumentsContract.renameDocument(resolver(), uri(old), aside) == null) throw new Exception("could not keep " + name);
            old = null;
        }
        String stale = there.remove(name + PART);
        if (stale != null) DocumentsContract.deleteDocument(resolver(), uri(stale));
        Uri part = DocumentsContract.createDocument(resolver(), uri(dir), "application/octet-stream", name + PART);
        if (part == null) throw new Exception("could not create " + name);
        try (ParcelFileDescriptor fd = resolver().openFileDescriptor(part, "w");
             FileOutputStream out = new FileOutputStream(fd.getFileDescriptor())) {
            out.write(bytes);
            out.getFD().sync();
        }
        if (old != null) DocumentsContract.deleteDocument(resolver(), uri(old));
        Uri done = DocumentsContract.renameDocument(resolver(), part, name);
        if (done == null) throw new Exception("could not name " + name);
        there.put(name, DocumentsContract.getDocumentId(done));
        return true;
    }

    private byte[] read(String docId) throws Exception { return read(resolver().openInputStream(uri(docId))); }

    private static byte[] read(InputStream in) throws Exception {
        try (InputStream src = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = src.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
