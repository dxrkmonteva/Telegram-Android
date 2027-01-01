package org.telegram.ui.Wthih;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.tgnet.TLRPC;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Whole chat histories kept on the phone: compressed text, tiny photo previews and, for as many of the
 * newest photos as asked, full copies. One download runs at a time and goes on where it stopped.
 */
final class WthihArchive {

    private WthihArchive() {
    }

    // Storage. One folder per chat: meta.json, part_N.gz with a JSON record per line, photos/.

    private static File root() {
        return new File(new File(ApplicationLoader.applicationContext.getFilesDir(), "wthih"), "archive");
    }

    private static File dir(int account, long dialogId) {
        return new File(root(), account + "_" + dialogId);
    }

    static JSONObject meta(int account, long dialogId) {
        return read(new File(dir(account, dialogId), "meta.json"));
    }

    private static JSONObject read(File file) {
        if (!file.isFile()) {
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int done = 0, n;
            while (done < data.length && (n = in.read(data, done, data.length - done)) > 0) {
                done += n;
            }
            return new JSONObject(new String(data, 0, done, StandardCharsets.UTF_8));
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private static void writeMeta(File dir, JSONObject meta) throws IOException {
        File temp = new File(dir, "meta.tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            out.write(meta.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!temp.renameTo(new File(dir, "meta.json"))) {
            throw new IOException("Не получается записать архив. Хватает ли места?");
        }
    }

    /** All chats of the account that have something saved. */
    static List<JSONObject> chats(int account) {
        List<JSONObject> result = new ArrayList<>();
        File[] dirs = root().listFiles();
        for (int i = 0; dirs != null && i < dirs.length; i++) {
            if (dirs[i].getName().startsWith(account + "_")) {
                JSONObject meta = read(new File(dirs[i], "meta.json"));
                if (meta != null) {
                    result.add(meta);
                }
            }
        }
        Collections.sort(result, (a, b) -> a.optString("title").compareToIgnoreCase(b.optString("title")));
        return result;
    }

    static void delete(int account, long dialogId) {
        delete(dir(account, dialogId));
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        for (int i = 0; children != null && i < children.length; i++) {
            delete(children[i]);
        }
        file.delete();
    }

    static long diskSize(int account, long dialogId) {
        return sizeOf(dir(account, dialogId));
    }

    private static long sizeOf(File file) {
        if (file.isFile()) {
            return file.length();
        }
        long sum = 0;
        File[] children = file.listFiles();
        for (int i = 0; children != null && i < children.length; i++) {
            sum += sizeOf(children[i]);
        }
        return sum;
    }

    static File photo(int account, long dialogId, int messageId) {
        return new File(new File(dir(account, dialogId), "photos"), messageId + ".jpg");
    }

    /** Saved records of one chat, oldest first. */
    static List<JSONObject> records(int account, long dialogId) throws IOException {
        TreeMap<Integer, JSONObject> result = new TreeMap<>();
        File[] files = dir(account, dialogId).listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            if (!files[i].getName().endsWith(".gz")) {
                continue;
            }
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(new FileInputStream(files[i])), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    JSONObject record = new JSONObject(line);
                    result.put(record.getInt("i"), record);
                }
            } catch (JSONException e) {
                FileLog.e(e);
            }
        }
        return new ArrayList<>(result.values());
    }

    static WthihCore.Msg message(JSONObject record) {
        WthihCore.Msg m = new WthihCore.Msg();
        m.id = record.optInt("i");
        m.date = record.optInt("d");
        m.sender = record.optString("s");
        m.text = record.optString("t");
        m.out = record.optBoolean("o");
        m.replyTo = record.optInt("r");
        return m;
    }

    private static JSONObject record(WthihLoader.Item item) throws JSONException {
        WthihCore.Msg m = item.message;
        JSONObject record = new JSONObject().put("i", m.id).put("d", m.date).put("s", m.sender).put("t", m.text);
        if (m.out) {
            record.put("o", true);
        }
        if (m.replyTo != 0) {
            record.put("r", m.replyTo);
        }
        // The few hundred bytes of blurred preview Telegram sends inside the message itself.
        TLRPC.PhotoSize stripped = stripped(item.raw);
        if (stripped != null) {
            record.put("p", Base64.encodeToString(stripped.bytes, Base64.NO_WRAP));
        }
        return record;
    }

    private static TLRPC.PhotoSize stripped(TLRPC.Message message) {
        List<TLRPC.PhotoSize> sizes = null;
        if (message.media != null && message.media.photo != null) {
            sizes = message.media.photo.sizes;
        } else if (message.media != null && message.media.document != null) {
            sizes = message.media.document.thumbs;
        }
        for (int i = 0; sizes != null && i < sizes.size(); i++) {
            if (sizes.get(i) instanceof TLRPC.TL_photoStrippedSize) {
                return sizes.get(i);
            }
        }
        return null;
    }

    // Downloading.

    static final class Plan {
        final long dialogId;
        final String title;
        /** Seconds; zero means from the very beginning or up to now. */
        final int from, to, sharp;

        Plan(long dialogId, String title, int from, int to, int sharp) {
            this.dialogId = dialogId;
            this.title = title;
            this.from = from;
            this.to = to;
            this.sharp = sharp;
        }

        static Plan of(JSONObject meta) {
            return new Plan(meta.optLong("dialog"), meta.optString("title"), meta.optInt("from"), meta.optInt("to"), meta.optInt("sharp"));
        }
    }

    // UI thread only.
    private static AtomicBoolean running;
    private static String status = "";

    static boolean running() {
        return running != null;
    }

    static String status() {
        return status;
    }

    static void pause() {
        if (running != null) {
            running.set(true);
            running = null;
            status = "Пауза. Докачается с того же места.";
        }
    }

    private static void status(AtomicBoolean cancelled, String value) {
        AndroidUtilities.runOnUIThread(() -> {
            if (running == cancelled) {
                status = value;
            }
        });
    }

    static void start(int account, List<Plan> plans, boolean wifiOnly) {
        if (running != null || plans.isEmpty()) {
            return;
        }
        final AtomicBoolean cancelled = new AtomicBoolean();
        running = cancelled;
        status = "Начинаю…";
        new Thread(() -> {
            String result = "Готово ✅";
            try {
                // Every chosen chat is listed from the start, so a pause does not lose the ones still waiting.
                for (Plan plan : plans) {
                    if (meta(account, plan.dialogId) == null) {
                        create(account, plan);
                    }
                }
                for (int i = 0; i < plans.size(); i++) {
                    Plan plan = plans.get(i);
                    String name = (plans.size() > 1 ? (i + 1) + "/" + plans.size() + " " : "") + plan.title;
                    download(account, plan, name, wifiOnly, cancelled);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                FileLog.e(e);
                result = "Остановился: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                        + " Скачанное сохранено.";
            }
            final String last = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (running == cancelled) {
                    running = null;
                    status = last;
                }
            });
        }, "wthih-archive").start();
    }

    private static JSONObject create(int account, Plan plan) throws Exception {
        File dir = dir(account, plan.dialogId);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Не получается создать папку архива.");
        }
        JSONObject meta = new JSONObject().put("dialog", plan.dialogId).put("title", plan.title)
                .put("from", plan.from).put("to", plan.to).put("sharp", plan.sharp);
        writeMeta(dir, meta);
        return meta;
    }

    private static void waitForNetwork(boolean wifiOnly, AtomicBoolean cancelled) throws InterruptedException {
        while (true) {
            if (cancelled.get()) {
                throw new InterruptedException();
            }
            if (!wifiOnly || ApplicationLoader.isConnectedToWiFi()) {
                return;
            }
            status(cancelled, "Жду Wi-Fi…");
            Thread.sleep(2000);
        }
    }

    /**
     * Goes from new to old in two passes: first whatever appeared since last time, then the older history
     * down to the chosen date. Both remember where they are after every page.
     */
    private static void download(int account, Plan plan, String name, boolean wifiOnly, AtomicBoolean cancelled) throws Exception {
        File dir = dir(account, plan.dialogId);
        JSONObject meta = meta(account, plan.dialogId);
        if (meta != null && (meta.optInt("from") != plan.from || meta.optInt("to") != plan.to)) {
            // Other dates were chosen: start over, so the archive holds exactly them.
            delete(dir);
            meta = null;
        }
        if (meta == null) {
            meta = create(account, plan);
        }
        meta.put("title", plan.title).put("sharp", plan.sharp);
        writeMeta(dir, meta);

        // New messages, only for archives without an end date.
        if (plan.to == 0 && meta.optInt("newest") > 0) {
            int known = meta.optInt("newest");
            while (true) {
                waitForNetwork(wifiOnly, cancelled);
                int cursor = meta.optInt("upCursor");
                List<WthihLoader.Item> page = WthihLoader.page(account, plan.dialogId, cursor, 0, cancelled);
                List<WthihLoader.Item> fresh = new ArrayList<>();
                boolean reached = page.isEmpty();
                int lowest = cursor;
                for (WthihLoader.Item item : page) {
                    if (item.raw.id <= known) {
                        reached = true;
                    } else {
                        fresh.add(item);
                    }
                    if (lowest == 0 || item.raw.id < lowest) {
                        lowest = item.raw.id;
                    }
                    if (cursor == 0 && item.raw.id > meta.optInt("upTop")) {
                        meta.put("upTop", item.raw.id);
                    }
                }
                save(account, plan, dir, meta, fresh, false, cancelled);
                if (reached) {
                    meta.put("newest", Math.max(known, meta.optInt("upTop")));
                    meta.remove("upCursor");
                    meta.remove("upTop");
                    writeMeta(dir, meta);
                    break;
                }
                meta.put("upCursor", lowest);
                writeMeta(dir, meta);
                status(cancelled, name + ": новые сообщения…");
                Thread.sleep(350);
            }
        }

        while (!meta.optBoolean("done")) {
            waitForNetwork(wifiOnly, cancelled);
            int cursor = meta.optInt("oldest");
            List<WthihLoader.Item> page = WthihLoader.page(account, plan.dialogId, cursor, cursor == 0 ? plan.to : 0, cancelled);
            List<WthihLoader.Item> wanted = new ArrayList<>();
            boolean done = page.isEmpty();
            int lowest = cursor;
            for (WthihLoader.Item item : page) {
                if (plan.from > 0 && item.raw.date < plan.from) {
                    done = true;
                } else {
                    wanted.add(item);
                }
                if (lowest == 0 || item.raw.id < lowest) {
                    lowest = item.raw.id;
                }
                if (cursor == 0 && item.raw.id > meta.optInt("newest")) {
                    meta.put("newest", item.raw.id);
                }
            }
            done |= !page.isEmpty() && lowest == cursor;
            save(account, plan, dir, meta, wanted, true, cancelled);
            meta.put("oldest", lowest).put("done", done);
            writeMeta(dir, meta);
            status(cancelled, name + ": " + meta.optInt("count") + " сообщений…");
            Thread.sleep(350);
        }
        prune(dir, plan.sharp);
    }

    private static void save(int account, Plan plan, File dir, JSONObject meta, List<WthihLoader.Item> items,
                             boolean history, AtomicBoolean cancelled) throws Exception {
        List<JSONObject> records = new ArrayList<>();
        for (WthihLoader.Item item : items) {
            if (item.message != null) {
                records.add(record(item));
            }
        }
        if (!records.isEmpty()) {
            int part = meta.optInt("parts");
            File temp = new File(dir, "part.tmp");
            try (Writer out = new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(temp)), StandardCharsets.UTF_8)) {
                for (JSONObject record : records) {
                    out.write(record.toString());
                    out.write('\n');
                }
            }
            if (!temp.renameTo(new File(dir, "part_" + part + ".gz"))) {
                throw new IOException("Не получается записать архив. Хватает ли места?");
            }
            meta.put("parts", part + 1).put("count", meta.optInt("count") + records.size());
        }
        // History comes newest first, so stopping at the limit keeps the newest photos. New arrivals are
        // all copied; the oldest copies beyond the limit are dropped at the end.
        File photos = new File(dir, "photos");
        for (WthihLoader.Item item : items) {
            TLRPC.MessageMedia media = item.raw.media;
            if (plan.sharp <= 0 || !(media instanceof TLRPC.TL_messageMediaPhoto) || media.photo == null) {
                continue;
            }
            File[] saved = photos.listFiles();
            if (history && saved != null && saved.length >= plan.sharp) {
                break;
            }
            File target = new File(photos, item.raw.id + ".jpg");
            if (!target.isFile()) {
                copyPhoto(account, item.raw, target, cancelled);
            }
        }
    }

    /** Fetches the large size of a photo and copies it next to the records. A failure only costs the photo. */
    private static void copyPhoto(int account, TLRPC.Message message, File target, AtomicBoolean cancelled) throws InterruptedException {
        TLRPC.Photo photo = message.media.photo;
        TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, 1280);
        if (size == null) {
            return;
        }
        FileLoader loader = FileLoader.getInstance(account);
        boolean requested = false;
        long deadline = System.currentTimeMillis() + 20000;
        while (System.currentTimeMillis() < deadline) {
            if (cancelled.get()) {
                throw new InterruptedException();
            }
            File[] places = {loader.getPathToMessage(message), loader.getPathToAttach(size, false), loader.getPathToAttach(size, true)};
            for (File file : places) {
                if (file != null && file.isFile() && file.length() > 0) {
                    copy(file, target);
                    return;
                }
            }
            if (!requested) {
                loader.loadFile(ImageLocation.getForPhoto(size, photo), message, "jpg", FileLoader.PRIORITY_LOW, 1);
                requested = true;
            }
            Thread.sleep(200);
        }
    }

    private static void copy(File from, File to) {
        File parent = to.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            return;
        }
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
        } catch (IOException e) {
            FileLog.e(e);
            to.delete();
        }
    }

    /** Keeps full copies of only the newest photos. */
    private static void prune(File dir, int keep) {
        File[] photos = new File(dir, "photos").listFiles();
        if (photos == null || photos.length <= keep) {
            return;
        }
        List<Integer> ids = new ArrayList<>();
        for (File file : photos) {
            try {
                ids.add(Integer.parseInt(file.getName().replace(".jpg", "")));
            } catch (NumberFormatException ignore) {
            }
        }
        Collections.sort(ids);
        for (int i = 0; i < ids.size() - keep; i++) {
            new File(new File(dir, "photos"), ids.get(i) + ".jpg").delete();
        }
    }
}
