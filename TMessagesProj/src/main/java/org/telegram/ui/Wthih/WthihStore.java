package org.telegram.ui.Wthih;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Results and settings, kept only on this phone. */
final class WthihStore {

    static final String DEFAULT_MODEL = "gemini-3.8-flash";

    private WthihStore() {
    }

    static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wthih", Context.MODE_PRIVATE);
    }

    static String apiKey() {
        return prefs().getString("key", "");
    }

    static String model() {
        String model = prefs().getString("model", DEFAULT_MODEL);
        return model.isEmpty() ? DEFAULT_MODEL : model;
    }

    static boolean bold() {
        return prefs().getBoolean("bold", true);
    }

    /** Where "ask the archive" looks: see the SEARCH_ constants of WthihEngine. */
    static int searchMode() {
        return prefs().getInt("search_mode", prefs().getBoolean("archive_search", false) ? 1 : 0);
    }

    static boolean smartReply() {
        return prefs().getBoolean("smart_reply", false);
    }

    static boolean detailed() {
        return prefs().getBoolean("detailed", false);
    }

    static boolean swearing() {
        return prefs().getBoolean("swearing", false);
    }

    static boolean voices() {
        return prefs().getBoolean("voices", true);
    }

    private static String today() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
    }

    static synchronized void countRequest() {
        int sent = requestsToday();
        prefs().edit().putString("requests_day", today()).putInt("requests", sent + 1).apply();
    }

    /** Requests sent to Gemini from this phone today. */
    static int requestsToday() {
        return today().equals(prefs().getString("requests_day", "")) ? prefs().getInt("requests", 0) : 0;
    }

    static boolean animations() {
        return prefs().getBoolean("animations", true);
    }

    static boolean winter() {
        return prefs().getBoolean("winter", true);
    }

    static boolean introAlways() {
        return prefs().getBoolean("intro_always", false);
    }

    /** True once for the first opening, or every time if asked for in the settings. */
    static boolean takeIntro() {
        boolean show = introAlways() || !prefs().getBoolean("intro_seen", false);
        prefs().edit().putBoolean("intro_seen", true).apply();
        return show;
    }

    /** A transcript never changes, so a voice message is sent to the model only once. */
    static String transcript(long voiceId) {
        JSONObject saved = read(new File(new File(root(), "voices"), voiceId + ".json"));
        return saved == null ? null : saved.optString("text");
    }

    static void saveTranscript(long voiceId, String text) {
        try {
            write(new File(new File(root(), "voices"), voiceId + ".json"), new JSONObject().put("text", text));
        } catch (org.json.JSONException e) {
            FileLog.e(e);
        }
    }

    static String style() {
        return WthihCore.style(bold(), swearing());
    }

    private static File root() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "wthih");
    }

    private static File blockFile(String key) {
        return new File(new File(root(), "blocks"), key + ".json");
    }

    private static File chatDir(String chatKey) {
        return new File(new File(root(), "reports"), chatKey);
    }

    static JSONObject block(String key) {
        return read(blockFile(key));
    }

    static void saveBlock(String key, JSONObject value) {
        write(blockFile(key), value);
    }

    static JSONObject report(String chatKey, String reportKey) {
        return read(new File(chatDir(chatKey), reportKey + ".json"));
    }

    static void saveReport(String chatKey, JSONObject report) {
        write(new File(chatDir(chatKey), report.optString("key") + ".json"), report);
    }

    /** Saved reports of one chat, newest first. */
    static List<JSONObject> reports(String chatKey) {
        List<JSONObject> result = new ArrayList<>();
        File[] files = chatDir(chatKey).listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            JSONObject report = read(files[i]);
            if (report != null) {
                result.add(report);
            }
        }
        Collections.sort(result, (a, b) -> Long.compare(b.optLong("created"), a.optLong("created")));
        return result;
    }

    static void deleteReport(String chatKey, String reportKey) {
        new File(chatDir(chatKey), reportKey + ".json").delete();
    }

    static void clearAll() {
        // A running download would go on writing into the folder being removed.
        WthihArchive.pause();
        delete(root());
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        for (int i = 0; children != null && i < children.length; i++) {
            delete(children[i]);
        }
        file.delete();
    }

    private static JSONObject read(File file) {
        if (!file.exists()) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            byte[] data = new byte[(int) file.length()];
            in.readFully(data);
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private static void write(File file, JSONObject value) {
        file.getParentFile().mkdirs();
        File temp = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(value.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            FileLog.e(e);
            temp.delete();
            return;
        }
        temp.renameTo(file);
    }
}
