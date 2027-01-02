package org.telegram.ui.Wthih;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Minimal client of the Gemini generateContent and embedding methods. */
final class WthihGemini {

    private volatile HttpURLConnection connection;

    void cancel() {
        HttpURLConnection c = connection;
        if (c != null) {
            new Thread(c::disconnect).start();
        }
    }

    /** Returns the model's text. With a schema the text is JSON of that shape. */
    String generate(String key, String model, String prompt, JSONObject schema) throws Exception {
        return generate(key, model, new JSONArray().put(new JSONObject().put("text", prompt)), schema);
    }

    String generate(String key, String model, JSONArray parts, JSONObject schema) throws Exception {
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
        if (schema != null) {
            body.put("generationConfig", new JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema));
        }
        HttpURLConnection c = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                + URLEncoder.encode(model, "UTF-8") + ":generateContent").openConnection();
        connection = c;
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(120000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            WthihStore.countRequest();
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException(describe(code, read(c.getErrorStream())));
            }
            return text(new JSONObject(read(c.getInputStream())));
        } finally {
            connection = null;
            c.disconnect();
        }
    }

    /** Too many requests: worth trying again a little later. */
    static final class Limit extends IOException {
        Limit(String message) {
            super(message);
        }
    }

    private static final String EMBEDDING = "gemini-embedding-2";

    /** One vector for every list of parts (a text, or a picture). */
    java.util.List<float[]> embed(String key, java.util.List<JSONArray> contents) throws Exception {
        JSONArray requests = new JSONArray();
        for (JSONArray parts : contents) {
            requests.put(new JSONObject()
                    .put("model", "models/" + EMBEDDING)
                    .put("content", new JSONObject().put("parts", parts))
                    .put("output_dimensionality", WthihIndex.SIZE));
        }
        HttpURLConnection c = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                + EMBEDDING + ":batchEmbedContents").openConnection();
        connection = c;
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(120000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            WthihStore.countRequest();
            try (OutputStream out = c.getOutputStream()) {
                out.write(new JSONObject().put("requests", requests).toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code != 200) {
                String message = describe(code, read(c.getErrorStream()));
                throw code == 429 || code == 503 ? new Limit(message) : new IOException(message);
            }
            JSONArray embeddings = new JSONObject(read(c.getInputStream())).getJSONArray("embeddings");
            if (embeddings.length() != contents.size()) {
                throw new IOException("Gemini вернул не все векторы.");
            }
            java.util.List<float[]> result = new java.util.ArrayList<>();
            for (int i = 0; i < embeddings.length(); i++) {
                JSONArray values = embeddings.getJSONObject(i).getJSONArray("values");
                float[] vector = new float[values.length()];
                for (int k = 0; k < vector.length; k++) {
                    vector[k] = (float) values.getDouble(k);
                }
                result.add(vector);
            }
            return result;
        } finally {
            connection = null;
            c.disconnect();
        }
    }

    private static String describe(int code, String body) {
        String detail = "";
        try {
            detail = new JSONObject(body).getJSONObject("error").optString("message");
        } catch (Exception ignore) {
        }
        if (code == 429) {
            return "Лимит запросов Gemini исчерпан. Попробуй позже: готовые части уже сохранены.\n" + detail;
        } else if (code == 401 || code == 403) {
            return "Gemini не принял ключ. Проверь его в настройках.\n" + detail;
        } else if (code == 404) {
            return "Модель не найдена. Выбери другую в настройках.\n" + detail;
        }
        return "Ошибка Gemini " + code + ". " + detail;
    }

    private static String text(JSONObject response) throws Exception {
        JSONArray candidates = response.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            throw new IOException("Gemini не дал ответа (запрос мог быть отклонён фильтром).");
        }
        JSONObject candidate = candidates.getJSONObject(0);
        String reason = candidate.optString("finishReason", "STOP");
        if (!"STOP".equals(reason)) {
            throw new IOException("Gemini не закончил ответ: " + reason);
        }
        JSONArray parts = candidate.getJSONObject("content").getJSONArray("parts");
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.getJSONObject(i);
            if (!part.optBoolean("thought")) {
                result.append(part.optString("text"));
            }
        }
        return result.toString();
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
