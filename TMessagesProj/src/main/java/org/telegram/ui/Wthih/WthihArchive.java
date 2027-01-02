package org.telegram.ui.Wthih;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.tgnet.ConnectionsManager;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    static File dir(int account, long dialogId) {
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
        JSONObject record = new JSONObject().put("i", m.id).put("d", m.date).put("s", m.sender).put("t", m.text + details(item.raw));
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

    /** What the description of a video or a file lacks: how long it is or how big. */
    private static String details(TLRPC.Message message) {
        TLRPC.Document document = message.media == null ? null : message.media.document;
        if (document == null) {
            return "";
        }
        boolean file = false;
        for (TLRPC.DocumentAttribute a : document.attributes) {
            if (a instanceof TLRPC.TL_documentAttributeVideo) {
                int seconds = (int) a.duration;
                return " (длится " + seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60 + ")";
            }
            if (a instanceof TLRPC.TL_documentAttributeAudio || a instanceof TLRPC.TL_documentAttributeSticker) {
                return "";
            }
            file |= a instanceof TLRPC.TL_documentAttributeFilename;
        }
        return file ? " (" + WthihSearch.size(document.size) + ")" : "";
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

    /** As many full photos as the chat has. */
    static final int ALL = Integer.MAX_VALUE;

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

    /** Numbers of the running download, replaced as a whole so that any thread can read them. */
    static final class Progress {
        /** Messages and full photos: done and expected, over all chosen chats. */
        final int messages, messagesTotal, photos, photosTotal, secondsLeft;
        /** For every chosen chat: messages done and expected, photos done and expected. */
        final Map<Long, int[]> chats;

        private Progress(Map<Long, int[]> chats, double perMessage, double perPhoto) {
            int m = 0, mt = 0, p = 0, pt = 0;
            for (int[] c : chats.values()) {
                m += c[0];
                mt += Math.max(c[0], c[1]);
                p += c[2];
                pt += Math.max(c[2], c[3]);
            }
            this.chats = chats;
            messages = m;
            messagesTotal = mt;
            photos = p;
            photosTotal = pt;
            secondsLeft = WthihSearch.left(mt - m, pt - p, perMessage, perPhoto);
        }
    }

    private static volatile Progress progress;

    /** Null until the chosen chats are counted. */
    static Progress progress() {
        return progress;
    }

    /** What the download thread counts for itself. */
    private static final class Run {
        final AtomicBoolean cancelled;
        final boolean wifiOnly;
        final Map<Long, int[]> chats = new LinkedHashMap<>();
        // Time actually spent loading, to tell how long the rest will take.
        int messages, photos;
        long messageTime, photoTime;

        Run(AtomicBoolean cancelled, boolean wifiOnly) {
            this.cancelled = cancelled;
            this.wifiOnly = wifiOnly;
        }

        void publish() {
            double perMessage = messages >= 300 ? messageTime / 1000.0 / messages : WthihSearch.PER_MESSAGE;
            double perPhoto = photos >= 5 ? photoTime / 1000.0 / photos : WthihSearch.PER_PHOTO;
            Map<Long, int[]> copy = new LinkedHashMap<>();
            for (Map.Entry<Long, int[]> entry : chats.entrySet()) {
                copy.put(entry.getKey(), entry.getValue().clone());
            }
            if (!cancelled.get()) {
                progress = new Progress(copy, perMessage, perPhoto);
            }
        }
    }

    // One thread at a time touches the files; a paused one leaves before the next begins.
    private static final Object LOCK = new Object();

    private interface Task {
        void run(Run run) throws Exception;
    }

    static void start(int account, List<Plan> plans, boolean wifiOnly) {
        if (!plans.isEmpty()) {
            start("Считаю, сколько качать…", wifiOnly, run -> run(account, plans, run));
        }
    }

    /** Prepares the meaning index of downloaded chats; it is kept up to date by later downloads. */
    static void prepare(int account, List<Long> dialogs, int photoLimit, boolean wifiOnly) {
        if (dialogs.isEmpty()) {
            return;
        }
        start("Готовлю умный поиск…", wifiOnly, run -> {
            for (long dialog : dialogs) {
                JSONObject meta = meta(account, dialog);
                if (meta != null) {
                    writeMeta(dir(account, dialog), meta.put("smart", true).put("smartPhotos", photoLimit));
                }
            }
            index(account, dialogs, run);
        });
    }

    // Done and expected vectors of the running preparation.
    private static volatile int[] preparing;

    static int[] preparing() {
        return preparing;
    }

    private static void index(int account, List<Long> dialogs, Run run) throws Exception {
        List<JSONObject> chosen = new ArrayList<>();
        int total = 0;
        for (long dialog : dialogs) {
            JSONObject meta = meta(account, dialog);
            if (meta != null && meta.optBoolean("smart")) {
                int[] missing = WthihSmart.missing(account, dialog, meta.optInt("smartPhotos"));
                if (missing[0] + missing[1] > 0) {
                    total += missing[0] + missing[1];
                    chosen.add(meta);
                }
            }
        }
        if (total == 0) {
            return;
        }
        final int all = total;
        final int[] done = new int[1];
        progress = null;
        preparing = new int[]{0, all};
        for (JSONObject meta : chosen) {
            String line = meta.optString("title") + ": умный поиск ";
            status(run.cancelled, line + done[0] + " из " + all);
            WthihSmart.index(account, meta.optLong("dialog"), meta.optInt("smartPhotos"), run.cancelled, new WthihSmart.Step() {
                @Override
                public void await() throws Exception {
                    waitForNetwork(account, run);
                }

                @Override
                public void done(int added, String note) {
                    done[0] += added;
                    preparing = new int[]{done[0], all};
                    status(run.cancelled, note != null ? note : line + done[0] + " из " + all);
                }
            });
        }
    }

    private static void start(String first, boolean wifiOnly, Task task) {
        if (running != null) {
            return;
        }
        final AtomicBoolean cancelled = new AtomicBoolean();
        running = cancelled;
        status = first;
        progress = null;
        preparing = null;
        new Thread(() -> {
            String result = "Готово ✅";
            try {
                synchronized (LOCK) {
                    task.run(new Run(cancelled, wifiOnly));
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
        // Keeps the process alive after the app is left, with a notification showing the numbers.
        WthihArchiveService.start();
    }

    private static void run(int account, List<Plan> plans, Run run) throws Exception {
        // Every chosen chat is listed from the start, so a pause does not lose the ones still waiting.
        for (Plan plan : plans) {
            JSONObject meta = meta(account, plan.dialogId);
            if (meta != null && (meta.optInt("from") != plan.from || meta.optInt("to") != plan.to)) {
                // Other dates were chosen: start over, so the archive holds exactly them.
                delete(dir(account, plan.dialogId));
                meta = null;
            }
            if (meta == null) {
                meta = create(account, plan);
            }
            waitForNetwork(account, run);
            int total = WthihLoader.count(account, plan.dialogId, plan.from, plan.to, run.cancelled);
            int photos = plan.sharp > 0 ? Math.min(plan.sharp,
                    WthihLoader.countPhotos(account, plan.dialogId, plan.from, plan.to, run.cancelled)) : 0;
            int seen = meta.optInt("seen", meta.optInt("count"));
            meta.put("title", plan.title).put("sharp", plan.sharp).put("total", total);
            writeMeta(dir(account, plan.dialogId), meta);
            run.chats.put(plan.dialogId, new int[]{meta.optBoolean("done") ? total : seen, total,
                    Math.min(photos, saved(account, plan.dialogId)), photos});
            run.publish();
        }
        for (int i = 0; i < plans.size(); i++) {
            Plan plan = plans.get(i);
            String name = (plans.size() > 1 ? (i + 1) + "/" + plans.size() + " " : "") + plan.title;
            status(run.cancelled, name + ": сообщения");
            download(account, plan, run);
            if (plan.sharp > 0) {
                status(run.cancelled, name + ": фото");
                photos(account, plan, run);
            }
            int[] numbers = run.chats.get(plan.dialogId);
            numbers[0] = numbers[1];
            numbers[2] = numbers[3];
            run.publish();
        }
        // Chats prepared for the smart search get what is new into their index.
        List<Long> dialogs = new ArrayList<>();
        for (Plan plan : plans) {
            dialogs.add(plan.dialogId);
        }
        index(account, dialogs, run);
    }

    private static int saved(int account, long dialogId) {
        String[] files = new File(dir(account, dialogId), "photos").list();
        return files == null ? 0 : files.length;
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

    private static void waitForNetwork(int account, Run run) throws Exception {
        boolean waited = false;
        while (true) {
            if (run.cancelled.get()) {
                throw new InterruptedException();
            }
            if (!run.wifiOnly || ApplicationLoader.isConnectedToWiFi()) {
                break;
            }
            if (!waited) {
                waited = true;
                status(run.cancelled, "Жду Wi-Fi…");
            }
            Thread.sleep(2000);
        }
        if (waited) {
            status(run.cancelled, "Качаю…");
        }
        if (root().getUsableSpace() < 200_000_000L && root().isDirectory()) {
            throw new IOException("На телефоне почти не осталось места.");
        }
        // Telegram puts its connection to sleep in the background; this wakes it.
        ConnectionsManager.getInstance(account).resumeNetworkMaybe();
    }

    /**
     * Goes from new to old in two passes: first whatever appeared since last time, then the older history
     * down to the chosen date. Both remember where they are after every page.
     */
    private static void download(int account, Plan plan, Run run) throws Exception {
        File dir = dir(account, plan.dialogId);
        JSONObject meta = meta(account, plan.dialogId);
        if (meta == null) {
            meta = create(account, plan);
        }

        // New messages, only for archives without an end date.
        if (plan.to == 0 && meta.optInt("newest") > 0) {
            int known = meta.optInt("newest");
            while (true) {
                waitForNetwork(account, run);
                long began = System.currentTimeMillis();
                int cursor = meta.optInt("upCursor");
                List<WthihLoader.Item> page = WthihLoader.page(account, plan.dialogId, 0, cursor, 0, run.cancelled);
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
                save(dir, meta, fresh);
                if (reached) {
                    meta.put("newest", Math.max(known, meta.optInt("upTop")));
                    meta.remove("upCursor");
                    meta.remove("upTop");
                } else {
                    meta.put("upCursor", lowest);
                }
                writeMeta(dir, meta);
                Thread.sleep(350);
                count(run, plan, meta, fresh.size(), System.currentTimeMillis() - began);
                if (reached) {
                    break;
                }
            }
        }

        while (!meta.optBoolean("done")) {
            waitForNetwork(account, run);
            long began = System.currentTimeMillis();
            int cursor = meta.optInt("oldest");
            List<WthihLoader.Item> page = WthihLoader.page(account, plan.dialogId, 0, cursor, cursor == 0 ? plan.to : 0, run.cancelled);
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
            save(dir, meta, wanted);
            meta.put("oldest", lowest).put("done", done);
            writeMeta(dir, meta);
            Thread.sleep(350);
            count(run, plan, meta, wanted.size(), System.currentTimeMillis() - began);
        }
    }

    private static void count(Run run, Plan plan, JSONObject meta, int added, long time) {
        int[] numbers = run.chats.get(plan.dialogId);
        numbers[0] = meta.optInt("seen");
        run.messages += added;
        run.messageTime += time;
        run.publish();
    }

    private static void save(File dir, JSONObject meta, List<WthihLoader.Item> items) throws Exception {
        meta.put("seen", meta.optInt("seen", meta.optInt("count")) + items.size());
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
    }

    /**
     * Full copies of the newest photos. Runs after the text and skips what is already here, so asking
     * for more photos later, or going on after a pause, only fetches the missing ones.
     */
    private static void photos(int account, Plan plan, Run run) throws Exception {
        File photos = new File(dir(account, plan.dialogId), "photos");
        int[] numbers = run.chats.get(plan.dialogId);
        int cursor = 0, passed = 0;
        while (passed < plan.sharp) {
            waitForNetwork(account, run);
            List<TLRPC.Message> page = WthihLoader.photos(account, plan.dialogId, cursor, plan.from, plan.to, run.cancelled);
            int lowest = cursor;
            for (TLRPC.Message message : page) {
                if (lowest == 0 || message.id < lowest) {
                    lowest = message.id;
                }
                if (passed >= plan.sharp) {
                    break;
                }
                if (message.media == null || message.media.photo == null) {
                    continue;
                }
                passed++;
                File target = new File(photos, message.id + ".jpg");
                if (!target.isFile()) {
                    waitForNetwork(account, run);
                    long began = System.currentTimeMillis();
                    copyPhoto(account, message, target, run.cancelled);
                    run.photos++;
                    run.photoTime += System.currentTimeMillis() - began;
                }
                numbers[2] = Math.max(numbers[2], passed);
                run.publish();
            }
            if (page.isEmpty() || lowest == cursor) {
                break;
            }
            cursor = lowest;
        }
        prune(dir(account, plan.dialogId), plan.sharp);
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
                    File parent = target.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        return;
                    }
                    // Fetched only for the archive: move it, so the phone does not keep two copies.
                    if (!requested || !file.renameTo(target)) {
                        copy(file, target);
                    }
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
