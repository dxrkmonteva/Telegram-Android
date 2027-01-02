package org.telegram.ui.Wthih;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs analyses. At most one per chat; ready results are reused instead of asking the model again. */
final class WthihEngine {

    /** Above this many requests the user is asked before anything is sent. */
    static final int CONFIRM_REQUESTS = 3;

    interface Listener {
        void onStatus(String status);
        void onConfirm(int messages, int requests, Runnable proceed, Runnable stop);
        void onReport(JSONObject report, boolean fromCache);
        void onError(String message);
    }

    static final class Job {
        final String chatKey;
        final AtomicBoolean cancelled = new AtomicBoolean();
        final WthihGemini gemini = new WthihGemini();
        String status = "Загружаю сообщения…";
        Listener listener;

        Job(String chatKey) {
            this.chatKey = chatKey;
        }

        void cancel() {
            cancelled.set(true);
            gemini.cancel();
            jobs.remove(chatKey, this);
        }
    }

    // Accessed on the UI thread only.
    private static final Map<String, Job> jobs = new HashMap<>();
    private static final ExecutorService executor = Executors.newCachedThreadPool();

    private WthihEngine() {
    }

    static String chatKey(int account, long dialogId, long topicId) {
        return account + "_" + dialogId + "_" + topicId;
    }

    static Job running(String chatKey) {
        return jobs.get(chatKey);
    }

    static Job start(int account, long dialogId, long topicId, WthihRange range, boolean force, Listener listener) {
        String chatKey = chatKey(account, dialogId, topicId);
        Job existing = jobs.get(chatKey);
        if (existing != null) {
            existing.listener = listener;
            return existing;
        }
        Job job = new Job(chatKey);
        job.listener = listener;
        jobs.put(chatKey, job);
        final String key = WthihStore.apiKey();
        final String model = WthihStore.model();
        final String style = WthihStore.style() + (WthihStore.detailed() ? WthihCore.DETAIL_REPORT : "");
        final boolean voices = WthihStore.voices();
        executor.execute(() -> run(job, account, dialogId, topicId, range, force, key, model, style, voices));
        return job;
    }

    private static void post(Job job, Runnable action) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!job.cancelled.get() && job.listener != null) {
                action.run();
            }
        });
    }

    private static void status(Job job, String status) {
        AndroidUtilities.runOnUIThread(() -> {
            job.status = status;
            if (!job.cancelled.get() && job.listener != null) {
                job.listener.onStatus(status);
            }
        });
    }

    private static void finish(Job job, Runnable action) {
        AndroidUtilities.runOnUIThread(() -> {
            jobs.remove(job.chatKey, job);
            if (!job.cancelled.get() && job.listener != null) {
                action.run();
            }
        });
    }

    private static void run(Job job, int account, long dialogId, long topicId, WthihRange range, boolean force, String key, String model, String style, boolean voices) {
        try {
            WthihLoader.Result loaded = WthihLoader.load(account, dialogId, topicId, range, job.cancelled);
            List<WthihCore.Msg> messages = loaded.messages;
            if (messages.isEmpty()) {
                finish(job, () -> job.listener.onError("В этом диапазоне нет сообщений."));
                return;
            }
            List<List<WthihCore.Msg>> voiceBatches = voices ? WthihCore.voiceBatches(messages) : new ArrayList<>();
            boolean confirmed = false;
            if (!voiceBatches.isEmpty()) {
                // Ask before transcribing; the number of text requests is an estimate until the words are known.
                int blockCount = WthihCore.split(messages).size();
                int expected = voiceBatches.size() + blockCount + (blockCount > 1 ? 1 : 0);
                if (expected > CONFIRM_REQUESTS) {
                    if (!confirm(job, messages.size(), expected)) {
                        return;
                    }
                    confirmed = true;
                }
                for (int i = 0; i < voiceBatches.size(); i++) {
                    checkCancelled(job);
                    status(job, "Слушаю голосовые: " + (i + 1) + " из " + voiceBatches.size() + "…");
                    WthihVoice.transcribe(account, job.gemini, key, model, voiceBatches.get(i), job.cancelled);
                }
            }
            String transcript = WthihCore.transcript(messages);
            String reportKey = WthihCore.sha256(WthihCore.PROMPT_VERSION + "\n" + model + "\n" + style + transcript);
            JSONObject saved = WthihStore.report(job.chatKey, reportKey);
            if (saved != null && !force) {
                finish(job, () -> job.listener.onReport(saved, true));
                return;
            }

            List<List<WthihCore.Msg>> blocks = WthihCore.split(messages);
            List<String> blockKeys = new ArrayList<>();
            // Only the final answer gets the tone, so changing it redoes one request, not every part.
            String blockStyle = blocks.size() == 1 ? style : "";
            int missing = 0;
            for (List<WthihCore.Msg> block : blocks) {
                String blockKey = WthihCore.sha256(WthihCore.PROMPT_VERSION + "\n" + model + "\n" + blockStyle + WthihCore.transcript(block));
                blockKeys.add(blockKey);
                if (WthihStore.block(blockKey) == null) {
                    missing++;
                }
            }
            int requests = missing + (blocks.size() > 1 ? 1 : 0);
            if (!confirmed && requests > CONFIRM_REQUESTS && !confirm(job, messages.size(), requests)) {
                return;
            }

            List<String> parts = new ArrayList<>();
            JSONObject report = null;
            int sent = 0;
            for (int i = 0; i < blocks.size(); i++) {
                checkCancelled(job);
                JSONObject part = force && blocks.size() == 1 ? null : WthihStore.block(blockKeys.get(i));
                if (part == null) {
                    status(job, "Разбираю: запрос " + (++sent) + " из " + Math.max(requests, sent) + "…");
                    String answer = job.gemini.generate(key, model, WthihCore.blockPrompt(WthihCore.transcript(blocks.get(i)), blockStyle), WthihCore.schema());
                    part = WthihCore.clean(new JSONObject(answer), blocks.get(i));
                    WthihStore.saveBlock(blockKeys.get(i), part);
                }
                parts.add(part.toString());
                report = part;
            }
            if (blocks.size() > 1) {
                checkCancelled(job);
                String mergeKey = WthihCore.sha256("merge\n" + model + "\n" + style + blockKeys);
                report = force ? null : WthihStore.block(mergeKey);
                if (report == null) {
                    status(job, "Собираю общий итог…");
                    String answer = job.gemini.generate(key, model, WthihCore.mergePrompt(parts, style), WthihCore.schema());
                    report = WthihCore.clean(new JSONObject(answer), messages);
                    WthihStore.saveBlock(mergeKey, report);
                }
            }

            JSONObject local = WthihCore.localSections(messages);
            JSONArray rangeJson = new JSONArray().put(messages.get(0).id).put(messages.get(messages.size() - 1).id);
            JSONObject result = new JSONObject()
                    .put("key", reportKey)
                    .put("created", System.currentTimeMillis())
                    .put("label", range.label)
                    .put("count", messages.size())
                    .put("truncated", loaded.truncated)
                    .put("range", rangeJson)
                    .put("hash", WthihCore.sha256(transcript))
                    .put("report", report)
                    .put("local", local)
                    .put("people", new JSONArray(WthihCore.people(messages)))
                    .put("sources", WthihCore.sources(messages, report, local));
            checkCancelled(job);
            WthihStore.saveReport(job.chatKey, result);
            finish(job, () -> job.listener.onReport(result, false));
        } catch (InterruptedException e) {
            finish(job, () -> {
            });
        } catch (Exception e) {
            FileLog.e(e);
            String message = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Не получилось: " + e.getClass().getSimpleName();
            finish(job, () -> job.listener.onError(message));
        }
    }

    private static void checkCancelled(Job job) throws InterruptedException {
        if (job.cancelled.get()) {
            throw new InterruptedException();
        }
    }

    private static boolean confirm(Job job, int messages, int requests) throws InterruptedException {
        final Boolean[] answer = new Boolean[1];
        post(job, () -> job.listener.onConfirm(messages, requests, () -> {
            synchronized (answer) {
                answer[0] = true;
                answer.notifyAll();
            }
        }, job::cancel));
        synchronized (answer) {
            while (answer[0] == null) {
                checkCancelled(job);
                answer.wait(200);
            }
        }
        return answer[0];
    }

    /** Compares a saved report with the chat as it is now. Costs no model requests. */
    static void checkOutdated(int account, long dialogId, long topicId, JSONObject saved, Runnable outdated) {
        executor.execute(() -> {
            try {
                JSONArray ids = saved.getJSONArray("range");
                WthihRange range = WthihRange.between(ids.getInt(0), ids.getInt(1));
                WthihLoader.Result loaded = WthihLoader.load(account, dialogId, topicId, range, new AtomicBoolean());
                if (!WthihCore.sha256(WthihCore.transcript(loaded.messages)).equals(saved.optString("hash"))) {
                    AndroidUtilities.runOnUIThread(outdated);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    interface Answer {
        void onAnswer(String text, boolean ok, JSONArray evidence);
    }

    interface Verdict {
        void onVerdict(JSONObject verdict);
        void onError(String message);
    }

    static final int VERDICT_LIMIT = 300;

    /** One request about the messages of a range. */
    private interface Request {
        String prompt(List<WthihCore.Msg> messages, String transcript, String style) throws Exception;
        JSONObject schema() throws Exception;
        JSONObject clean(JSONObject answer, List<WthihCore.Msg> messages) throws Exception;
    }

    /** Judges the argument in a range. */
    static Job verdict(int account, long dialogId, long topicId, WthihRange range, Verdict callback) {
        return single(account, dialogId, topicId, range, "verdict", new Request() {
            @Override
            public String prompt(List<WthihCore.Msg> messages, String transcript, String style) throws Exception {
                if (messages.size() > VERDICT_LIMIT) {
                    throw new IOException("Слишком длинный спор: " + messages.size() + " сообщений, а можно до " + VERDICT_LIMIT + ".");
                }
                return WthihCore.verdictPrompt(transcript, style);
            }

            @Override
            public JSONObject schema() throws Exception {
                return WthihCore.verdictSchema();
            }

            @Override
            public JSONObject clean(JSONObject answer, List<WthihCore.Msg> messages) throws Exception {
                return WthihCore.cleanVerdict(answer, messages);
            }
        }, false, callback);
    }

    /** The joke lie detector on one message; the few messages before it are its context. */
    static Job lie(int account, long dialogId, long topicId, int messageId, Verdict callback) {
        WthihRange range = new WthihRange();
        range.toId = messageId;
        range.maxCount = 15;
        return single(account, dialogId, topicId, range, "lie", new Request() {
            @Override
            public String prompt(List<WthihCore.Msg> messages, String transcript, String style) throws Exception {
                if (messages.get(messages.size() - 1).id != messageId) {
                    throw new IOException("В этом сообщении нечего проверять.");
                }
                return WthihCore.liePrompt(transcript, messageId, style);
            }

            @Override
            public JSONObject schema() throws Exception {
                return WthihCore.lieSchema();
            }

            @Override
            public JSONObject clean(JSONObject answer, List<WthihCore.Msg> messages) throws Exception {
                WthihCore.Msg checked = messages.get(messages.size() - 1);
                return WthihCore.cleanLie(answer).put("who", checked.sender).put("quote", checked.text);
            }
        }, false, callback);
    }

    /** New Year predictions from the latest messages. */
    static Job predictions(int account, long dialogId, long topicId, int year, Verdict callback) {
        return single(account, dialogId, topicId, WthihRange.last(300), "predictions" + year, new Request() {
            @Override
            public String prompt(List<WthihCore.Msg> messages, String transcript, String style) {
                return WthihCore.predictionPrompt(transcript, year, style);
            }

            @Override
            public JSONObject schema() throws Exception {
                return WthihCore.predictionSchema();
            }

            @Override
            public JSONObject clean(JSONObject answer, List<WthihCore.Msg> messages) throws Exception {
                return WthihCore.cleanPredictions(answer, messages);
            }
        }, true, callback);
    }

    private interface Work {
        JSONObject run(Job job, String key, String model, String style) throws Exception;
    }

    /** One job for the chat on a worker thread. Returns null when something is already running. */
    private static Job work(String chatKey, Work work, Verdict callback) {
        if (jobs.containsKey(chatKey)) {
            return null;
        }
        Job job = new Job(chatKey);
        jobs.put(chatKey, job);
        final String key = WthihStore.apiKey();
        final String model = WthihStore.model();
        final String style = WthihStore.style();
        executor.execute(() -> {
            try {
                final JSONObject result = work.run(job, key, model, style);
                AndroidUtilities.runOnUIThread(() -> {
                    jobs.remove(chatKey, job);
                    if (!job.cancelled.get()) {
                        callback.onVerdict(result);
                    }
                });
            } catch (Exception e) {
                FileLog.e(e);
                String message = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Не получилось: " + e.getClass().getSimpleName();
                AndroidUtilities.runOnUIThread(() -> {
                    jobs.remove(chatKey, job);
                    if (!job.cancelled.get()) {
                        callback.onError(message);
                    }
                });
            }
        });
        return job;
    }

    static final int SEARCH_TELEGRAM = 0, SEARCH_ARCHIVE = 1, SEARCH_SMART = 2;
    private static final int SMART_PIECES = 8, SMART_PHOTOS = 3, SMART_HISTORY = 1000, SIMILAR = 6;

    /** Looks by meaning and by words at once, shows the model the closest photos too. */
    private static JSONObject smartSearch(Job job, String key, String model, String style, int account, long dialogId,
                                          String question, boolean detailed) throws Exception {
        List<JSONObject> records = WthihArchive.records(account, dialogId);
        byte[] query = WthihSmart.vector(job.gemini, key, question);
        checkCancelled(job);
        Map<Integer, Integer> position = new HashMap<>();
        List<String> texts = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            position.put(records.get(i).optInt("i"), i);
            texts.add(records.get(i).optString("s") + " " + records.get(i).optString("t"));
        }
        java.util.TreeSet<Integer> chosen = new java.util.TreeSet<>();
        for (WthihIndex.Entry e : WthihIndex.nearest(WthihSmart.text(account, dialogId), query, SMART_PIECES)) {
            Integer from = position.get(e.first), to = position.get(e.last);
            for (int i = from == null || to == null ? 1 : from; from != null && to != null && i <= to; i++) {
                chosen.add(i);
            }
        }
        chosen.addAll(WthihSearch.around(WthihSearch.rank(texts, java.util.Collections.singletonList(question), 12), records.size(), 2, 2));
        List<WthihCore.Msg> messages = new ArrayList<>();
        for (int i : chosen) {
            messages.add(WthihArchive.message(records.get(i)));
        }

        // Photos close to the question by meaning, when they were indexed.
        JSONArray photos = new JSONArray();
        JSONArray images = new JSONArray();
        JSONObject meta = WthihArchive.meta(account, dialogId);
        if (meta != null && meta.optInt("smartPhotos") > 0) {
            for (WthihIndex.Entry e : WthihIndex.nearest(WthihSmart.pictures(account, dialogId), query, SMART_PHOTOS)) {
                java.io.File file = WthihArchive.photo(account, dialogId, e.first);
                JSONObject image = file.isFile() ? WthihSmart.image(file) : null;
                if (image != null) {
                    images.put(new JSONObject().put("text", "Фото из сообщения #" + e.first + ":")).put(image);
                    photos.put(new JSONObject().put("id", e.first).put("photo", file.getAbsolutePath()));
                }
            }
        }
        checkCancelled(job);
        if (messages.isEmpty() && photos.length() == 0) {
            return new JSONObject().put("answer", "Ничего похожего в архиве не нашлось.").put("evidence", new JSONArray());
        }
        JSONArray parts = new JSONArray().put(new JSONObject().put("text",
                (detailed ? WthihCore.DETAIL_ANSWER : "") + WthihCore.smartArchivePrompt(WthihCore.transcript(messages), question, style)));
        for (int i = 0; i < images.length(); i++) {
            parts.put(images.get(i));
        }
        String answer = job.gemini.generate(key, model, parts, null).trim();
        return new JSONObject().put("answer", answer).put("evidence", WthihCore.evidence(answer, messages)).put("photos", photos);
    }

    /** Three replies that rest on the gist of a long stretch of the chat and on the user's own manner. */
    static Job smartReply(int account, long dialogId, long topicId, int messageId, boolean detailed, Verdict callback) {
        final boolean swearing = WthihStore.swearing();
        return work(chatKey(account, dialogId, topicId), (job, key, model, style) -> {
            List<WthihCore.Msg> history = new ArrayList<>();
            int cursor = messageId + 1;
            while (history.size() < SMART_HISTORY) {
                List<WthihLoader.Item> page = WthihLoader.page(account, dialogId, topicId, cursor, 0, job.cancelled);
                int lowest = cursor;
                for (WthihLoader.Item item : page) {
                    lowest = Math.min(lowest, item.raw.id);
                    if (item.message != null && history.size() < SMART_HISTORY) {
                        history.add(item.message);
                    }
                }
                if (page.isEmpty() || lowest == cursor) {
                    break;
                }
                cursor = lowest;
            }
            java.util.Collections.reverse(history);
            if (history.isEmpty() || history.get(history.size() - 1).id != messageId) {
                throw new IOException("На это сообщение нечего отвечать.");
            }
            String me = "";
            for (WthihCore.Msg m : history) {
                if (m.out) {
                    me = m.sender;
                }
            }
            String similar = similar(job, key, account, dialogId, history);
            checkCancelled(job);
            String answer = job.gemini.generate(key, model,
                    (detailed ? WthihCore.DETAIL_GIST : "")
                            + WthihCore.smartReplyPrompt(WthihCore.transcript(history), similar, messageId, me, swearing),
                    WthihCore.smartReplySchema());
            JSONObject parsed = new JSONObject(answer);
            return WthihCore.cleanReplies(parsed).put("gist", parsed.optString("gist").trim()).put("read", history.size());
        }, callback);
    }

    /** Earlier places of the archived chat that look like this one and where the user said something. */
    private static String similar(Job job, String key, int account, long dialogId, List<WthihCore.Msg> history) throws Exception {
        List<JSONObject> records = WthihArchive.records(account, dialogId);
        // Only what is older than the history the model already reads.
        int older = history.get(0).id;
        while (!records.isEmpty() && records.get(records.size() - 1).optInt("i") >= older) {
            records.remove(records.size() - 1);
        }
        if (records.isEmpty()) {
            return "";
        }
        java.util.TreeSet<Integer> chosen = new java.util.TreeSet<>();
        if (WthihSmart.indexed(account, dialogId)) {
            StringBuilder situation = new StringBuilder();
            for (WthihCore.Msg m : history.subList(Math.max(0, history.size() - 5), history.size())) {
                situation.append(m.sender).append(": ").append(m.text).append('\n');
            }
            byte[] query = WthihSmart.vector(job.gemini, key, situation.toString());
            Map<Integer, Integer> position = new HashMap<>();
            for (int i = 0; i < records.size(); i++) {
                position.put(records.get(i).optInt("i"), i);
            }
            int found = 0;
            for (WthihIndex.Entry e : WthihIndex.nearest(WthihSmart.text(account, dialogId), query, SIMILAR * 5)) {
                Integer from = position.get(e.first), to = position.get(e.last);
                if (from == null || to == null || found >= SIMILAR) {
                    continue;
                }
                boolean mine = false;
                for (int i = from; i <= to; i++) {
                    mine |= records.get(i).optBoolean("o");
                }
                if (mine) {
                    found++;
                    for (int i = from; i <= to; i++) {
                        chosen.add(i);
                    }
                }
            }
        } else {
            List<String> texts = new ArrayList<>(records.size());
            for (JSONObject record : records) {
                texts.add(record.optString("t"));
            }
            List<String> words = java.util.Collections.singletonList(history.get(history.size() - 1).text);
            chosen.addAll(WthihSearch.around(WthihSearch.rank(texts, words, SIMILAR), records.size(), 1, 4));
        }
        List<WthihCore.Msg> messages = new ArrayList<>();
        for (int i : chosen) {
            messages.add(WthihArchive.message(records.get(i)));
        }
        return WthihCore.transcript(messages);
    }

    /** Finds an answer anywhere in the chat: one request picks search words, one answers from what was found. */
    static Job archive(int account, long dialogId, long topicId, String question, int mode, boolean detailed, Verdict callback) {
        final boolean saved = mode == SEARCH_ARCHIVE;
        return work(chatKey(account, dialogId, topicId), (job, key, model, style) -> {
            if (mode == SEARCH_SMART) {
                return smartSearch(job, key, model, style, account, dialogId, question, detailed);
            }
            String words = job.gemini.generate(key, model, WthihCore.searchPrompt(question), WthihCore.searchSchema());
            List<String> queries = WthihCore.cleanQueries(new JSONObject(words));
            checkCancelled(job);
            List<WthihCore.Msg> messages = new ArrayList<>();
            // Records by message id, for the previews shown under the answer.
            Map<Integer, JSONObject> photos = new HashMap<>();
            if (saved) {
                // The question's own words count too, in case the model's guesses miss.
                List<String> wanted = new ArrayList<>(queries);
                wanted.add(question);
                List<JSONObject> records = WthihArchive.records(account, dialogId);
                List<String> texts = new ArrayList<>(records.size());
                for (JSONObject record : records) {
                    texts.add(record.optString("s") + " " + record.optString("t"));
                }
                for (int i : WthihSearch.around(WthihSearch.rank(texts, wanted, 30), records.size(), 3, 3)) {
                    JSONObject record = records.get(i);
                    messages.add(WthihArchive.message(record));
                    if (record.has("p")) {
                        photos.put(record.optInt("i"), record);
                    }
                }
            } else if (!queries.isEmpty()) {
                messages = WthihLoader.search(account, dialogId, topicId, queries, job.cancelled);
            }
            checkCancelled(job);
            if (messages.isEmpty()) {
                return new JSONObject().put("answer", "В архиве ничего не нашлось по словам: " + android.text.TextUtils.join(", ", queries))
                        .put("evidence", new JSONArray());
            }
            String answer = job.gemini.generate(key, model,
                    (detailed ? WthihCore.DETAIL_ANSWER : "") + WthihCore.archivePrompt(WthihCore.transcript(messages), question, style), null).trim();
            JSONArray evidence = WthihCore.evidence(answer, messages);
            for (int i = 0; i < evidence.length(); i++) {
                JSONObject item = evidence.getJSONObject(i);
                JSONObject record = photos.get(item.optInt("id"));
                if (record != null) {
                    item.put("preview", record.optString("p"));
                    java.io.File file = WthihArchive.photo(account, dialogId, item.optInt("id"));
                    if (file.isFile()) {
                        item.put("photo", file.getAbsolutePath());
                    }
                }
            }
            return new JSONObject().put("answer", answer).put("evidence", evidence);
        }, callback);
    }

    /** Three replies to a message; the messages before it are the context. */
    static Job replies(int account, long dialogId, long topicId, int messageId, Verdict callback) {
        WthihRange range = new WthihRange();
        range.toId = messageId;
        range.maxCount = 20;
        final boolean swearing = WthihStore.swearing();
        return single(account, dialogId, topicId, range, "replies" + swearing, new Request() {
            @Override
            public String prompt(List<WthihCore.Msg> messages, String transcript, String style) throws Exception {
                if (messages.get(messages.size() - 1).id != messageId) {
                    throw new IOException("На это сообщение нечего отвечать.");
                }
                String me = "";
                for (WthihCore.Msg m : messages) {
                    if (m.out) {
                        me = m.sender;
                    }
                }
                return WthihCore.replyPrompt(transcript, messageId, me, swearing);
            }

            @Override
            public JSONObject schema() throws Exception {
                return WthihCore.replySchema();
            }

            @Override
            public JSONObject clean(JSONObject answer, List<WthihCore.Msg> messages) throws Exception {
                return WthihCore.cleanReplies(answer);
            }
        }, false, callback);
    }

    /** The sarcastic conclusion about two people; the numbers are already counted. */
    static Job pair(String chatKey, String facts, String transcript, Verdict callback) {
        return work(chatKey, (job, key, model, style) -> {
            String answer = job.gemini.generate(key, model, WthihCore.pairPrompt(facts, transcript, style), WthihCore.pairSchema());
            return new JSONObject(answer);
        }, callback);
    }

    static final int BRIEF_MESSAGES = 40;

    /** One request about the unread messages of several chats. */
    static Job brief(int account, long[] dialogs, int[] readMaxIds, String[] titles, Verdict callback) {
        return work(account + "_brief", (job, key, model, style) -> {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < dialogs.length; i++) {
                checkCancelled(job);
                WthihRange range = WthihRange.unread(readMaxIds[i]);
                range.maxCount = BRIEF_MESSAGES;
                all.append("\n=== ЧАТ ").append(i + 1).append(": ").append(titles[i]).append('\n');
                try {
                    all.append(WthihCore.transcript(WthihLoader.load(account, dialogs[i], 0, range, job.cancelled).messages));
                } catch (IOException e) {
                    // One unreadable chat must not spoil the rest.
                    FileLog.e(e);
                }
            }
            String cacheKey = WthihCore.sha256("brief\n" + model + "\n" + style + all);
            JSONObject cached = WthihStore.block(cacheKey);
            if (cached == null) {
                String answer = job.gemini.generate(key, model, WthihCore.briefPrompt(all.toString(), style), WthihCore.briefSchema());
                cached = WthihCore.cleanBrief(new JSONObject(answer), dialogs.length);
                WthihStore.saveBlock(cacheKey, cached);
            }
            return cached;
        }, callback);
    }

    /**
     * Runs a request and remembers the answer for the same messages; fresh asks again anyway.
     * Returns null when something is already running for this chat.
     */
    private static Job single(int account, long dialogId, long topicId, WthihRange range, String kind, Request request, boolean fresh, Verdict callback) {
        String chatKey = chatKey(account, dialogId, topicId);
        if (jobs.containsKey(chatKey)) {
            return null;
        }
        Job job = new Job(chatKey);
        jobs.put(chatKey, job);
        final String key = WthihStore.apiKey();
        final String model = WthihStore.model();
        final String style = WthihStore.style();
        executor.execute(() -> {
            try {
                List<WthihCore.Msg> messages = WthihLoader.load(account, dialogId, topicId, range, job.cancelled).messages;
                if (messages.isEmpty()) {
                    throw new IOException("В этом диапазоне нет сообщений.");
                }
                String transcript = WthihCore.transcript(messages);
                String cacheKey = WthihCore.sha256(kind + "\n" + model + "\n" + style + transcript);
                JSONObject cached = fresh ? null : WthihStore.block(cacheKey);
                if (cached == null) {
                    String prompt = request.prompt(messages, transcript, style);
                    String answer = job.gemini.generate(key, model, prompt, request.schema());
                    cached = request.clean(new JSONObject(answer), messages);
                    WthihStore.saveBlock(cacheKey, cached);
                }
                final JSONObject result = cached;
                AndroidUtilities.runOnUIThread(() -> {
                    jobs.remove(chatKey, job);
                    if (!job.cancelled.get()) {
                        callback.onVerdict(result);
                    }
                });
            } catch (Exception e) {
                FileLog.e(e);
                String message = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Не получилось: " + e.getClass().getSimpleName();
                AndroidUtilities.runOnUIThread(() -> {
                    jobs.remove(chatKey, job);
                    if (!job.cancelled.get()) {
                        callback.onError(message);
                    }
                });
            }
        });
        return job;
    }

    interface Loaded {
        /** null when the history could not be read. */
        void onMessages(List<WthihCore.Msg> messages);
    }

    /** Reads history from Telegram only; nothing goes to the model. */
    static void history(int account, long dialogId, long topicId, int count, AtomicBoolean cancelled, Loaded callback) {
        executor.execute(() -> {
            List<WthihCore.Msg> messages = null;
            try {
                messages = WthihLoader.load(account, dialogId, topicId, WthihRange.last(count), cancelled).messages;
            } catch (Exception e) {
                FileLog.e(e);
            }
            final List<WthihCore.Msg> result = messages;
            AndroidUtilities.runOnUIThread(() -> {
                if (!cancelled.get()) {
                    callback.onMessages(result);
                }
            });
        });
    }

    /** Answers a question about an analysed range; repeated questions come from the saved report. */
    static void ask(int account, long dialogId, long topicId, JSONObject saved, String question, boolean detailed, Answer callback) {
        String chatKey = chatKey(account, dialogId, topicId);
        final String key = WthihStore.apiKey();
        final String model = WthihStore.model();
        final String style = WthihStore.style();
        final String qa = question.trim().toLowerCase() + (style.isEmpty() ? "" : "|" + WthihCore.sha256(style).substring(0, 8))
                + (detailed ? "|more" : "");
        JSONObject cache = saved.optJSONObject("qa");
        if (cache != null && cache.has(qa)) {
            JSONObject quotes = saved.optJSONObject("ev");
            callback.onAnswer(cache.optString(qa), true, quotes == null ? null : quotes.optJSONArray(qa));
            return;
        }
        executor.execute(() -> {
            try {
                JSONArray ids = saved.getJSONArray("range");
                WthihRange range = WthihRange.between(ids.getInt(0), ids.getInt(1));
                List<WthihCore.Msg> messages = WthihLoader.load(account, dialogId, topicId, range, new AtomicBoolean()).messages;
                String context = WthihCore.transcript(messages);
                if (context.length() > 80000) {
                    // Too long to resend whole: the ready analysis plus the newest messages.
                    context = "Разбор всей переписки:\n" + saved.getJSONObject("report") + "\n\nПоследние сообщения:\n"
                            + context.substring(context.length() - 40000);
                }
                String answer = new WthihGemini().generate(key, model,
                        (detailed ? WthihCore.DETAIL_ANSWER : "") + WthihCore.questionPrompt(context, question, style), null);
                JSONArray evidence = WthihCore.evidence(answer, messages);
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        JSONObject quotes = saved.optJSONObject("ev");
                        if (quotes == null) {
                            quotes = new JSONObject();
                            saved.put("ev", quotes);
                        }
                        quotes.put(qa, evidence);
                        JSONObject stored = saved.optJSONObject("qa");
                        if (stored == null) {
                            stored = new JSONObject();
                            saved.put("qa", stored);
                        }
                        stored.put(qa, answer);
                        if (WthihStore.report(chatKey, saved.optString("key")) != null) {
                            WthihStore.saveReport(chatKey, saved);
                        }
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                    callback.onAnswer(answer, true, evidence);
                });
            } catch (Exception e) {
                FileLog.e(e);
                String message = e.getMessage() == null ? "Не получилось получить ответ." : e.getMessage();
                AndroidUtilities.runOnUIThread(() -> callback.onAnswer(message, false, null));
            }
        });
    }
}
