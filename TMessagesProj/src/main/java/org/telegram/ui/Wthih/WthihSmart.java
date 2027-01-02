package org.telegram.ui.Wthih;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** Building the meaning index of an archived chat and looking things up in it. */
final class WthihSmart {

    private WthihSmart() {
    }

    private static final int TEXT_BATCH = 20, PHOTO_BATCH = 5;

    private static File textFile(int account, long dialogId) {
        return new File(WthihArchive.dir(account, dialogId), "vectors.bin");
    }

    private static File photoFile(int account, long dialogId) {
        return new File(WthihArchive.dir(account, dialogId), "photos.bin");
    }

    static List<WthihIndex.Entry> text(int account, long dialogId) throws IOException {
        return WthihIndex.read(textFile(account, dialogId));
    }

    static List<WthihIndex.Entry> pictures(int account, long dialogId) throws IOException {
        return WthihIndex.read(photoFile(account, dialogId));
    }

    static boolean indexed(int account, long dialogId) {
        return textFile(account, dialogId).length() > 0;
    }

    static int pieceCount(int account, long dialogId) {
        return (int) (textFile(account, dialogId).length() / (8 + WthihIndex.SIZE));
    }

    static int pictureCount(int account, long dialogId) {
        return (int) (photoFile(account, dialogId).length() / (8 + WthihIndex.SIZE));
    }

    private static List<WthihCore.Msg> messages(int account, long dialogId) throws IOException {
        List<WthihCore.Msg> result = new ArrayList<>();
        for (JSONObject record : WthihArchive.records(account, dialogId)) {
            result.add(WthihArchive.message(record));
        }
        return result;
    }

    /** Saved photos that still need a vector, newest first, among the newest "limit" ones. */
    private static List<Integer> missingPictures(int account, long dialogId, int limit) throws IOException {
        String[] names = new File(WthihArchive.dir(account, dialogId), "photos").list();
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; names != null && i < names.length; i++) {
            try {
                ids.add(Integer.parseInt(names[i].replace(".jpg", "")));
            } catch (NumberFormatException ignore) {
            }
        }
        Collections.sort(ids, Collections.reverseOrder());
        Set<Integer> done = new HashSet<>();
        for (WthihIndex.Entry e : pictures(account, dialogId)) {
            done.add(e.first);
        }
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < ids.size() && i < limit; i++) {
            if (!done.contains(ids.get(i))) {
                result.add(ids.get(i));
            }
        }
        return result;
    }

    /** Requests still needed: pieces of text and photos without a vector. */
    static int[] missing(int account, long dialogId, int photoLimit) throws IOException {
        int pieces = WthihIndex.pieces(messages(account, dialogId), WthihIndex.ranges(text(account, dialogId))).size();
        return new int[]{pieces, photoLimit > 0 ? missingPictures(account, dialogId, photoLimit).size() : 0};
    }

    /** A saved photo, made smaller: the model does not need more to know what is on it. */
    static JSONObject image(File file) throws Exception {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        int side = Math.max(options.outWidth, options.outHeight);
        options = new BitmapFactory.Options();
        options.inSampleSize = side > 1200 ? 2 : 1;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (bitmap == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out);
        bitmap.recycle();
        return new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg")
                .put("data", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)));
    }

    interface Step {
        /** Before each request: waits for the network and throws when paused. */
        void await() throws Exception;

        void done(int added, String note);
    }

    /** Sends one batch, waiting out the per-minute limit. A day's limit comes through as the error. */
    private static List<float[]> embed(WthihGemini gemini, String key, List<JSONArray> batch, Step step) throws Exception {
        for (int attempt = 0; ; attempt++) {
            step.await();
            try {
                return gemini.embed(key, batch);
            } catch (WthihGemini.Limit e) {
                if (attempt == 3) {
                    throw new IOException("Лимит Gemini на сегодня, похоже, кончился. Сделанное сохранено: нажми «Подготовить» позже.\n" + e.getMessage());
                }
                step.done(0, "Лимит в минуту, жду…");
                for (int i = 0; i < 30 * (attempt + 1); i++) {
                    step.await();
                    Thread.sleep(1000);
                }
            }
        }
    }

    /** Adds whatever the index of this chat still lacks. Every batch is saved at once. */
    static void index(int account, long dialogId, int photoLimit, AtomicBoolean cancelled, Step step) throws Exception {
        String key = WthihStore.apiKey();
        if (key.isEmpty()) {
            throw new IOException("Нет ключа Gemini.");
        }
        WthihGemini gemini = new WthihGemini();
        List<WthihIndex.Piece> pieces = WthihIndex.pieces(messages(account, dialogId), WthihIndex.ranges(text(account, dialogId)));
        for (int from = 0; from < pieces.size(); from += TEXT_BATCH) {
            List<WthihIndex.Piece> part = pieces.subList(from, Math.min(pieces.size(), from + TEXT_BATCH));
            List<JSONArray> batch = new ArrayList<>();
            for (WthihIndex.Piece piece : part) {
                batch.add(new JSONArray().put(new JSONObject().put("text", WthihIndex.document(piece.text))));
            }
            List<float[]> vectors = embed(gemini, key, batch, step);
            List<WthihIndex.Entry> entries = new ArrayList<>();
            for (int i = 0; i < part.size(); i++) {
                entries.add(new WthihIndex.Entry(part.get(i).first, part.get(i).last, WthihIndex.pack(vectors.get(i))));
            }
            WthihIndex.append(textFile(account, dialogId), entries);
            step.done(entries.size(), null);
            Thread.sleep(1500);
        }
        if (photoLimit <= 0) {
            return;
        }
        List<Integer> ids = missingPictures(account, dialogId, photoLimit);
        for (int from = 0; from < ids.size(); from += PHOTO_BATCH) {
            List<JSONArray> batch = new ArrayList<>();
            List<Integer> taken = new ArrayList<>();
            int end = Math.min(ids.size(), from + PHOTO_BATCH);
            for (int id : ids.subList(from, end)) {
                JSONObject image = image(WthihArchive.photo(account, dialogId, id));
                if (image != null) {
                    batch.add(new JSONArray().put(image));
                    taken.add(id);
                }
            }
            if (batch.isEmpty()) {
                continue;
            }
            List<float[]> vectors = embed(gemini, key, batch, step);
            List<WthihIndex.Entry> entries = new ArrayList<>();
            for (int i = 0; i < taken.size(); i++) {
                entries.add(new WthihIndex.Entry(taken.get(i), taken.get(i), WthihIndex.pack(vectors.get(i))));
            }
            WthihIndex.append(photoFile(account, dialogId), entries);
            step.done(entries.size(), null);
            Thread.sleep(1500);
        }
    }

    /** The vector of a question or a situation. */
    static byte[] vector(WthihGemini gemini, String key, String text) throws Exception {
        List<JSONArray> one = Collections.singletonList(new JSONArray().put(new JSONObject().put("text", WthihIndex.query(text))));
        return WthihIndex.pack(gemini.embed(key, one).get(0));
    }
}
