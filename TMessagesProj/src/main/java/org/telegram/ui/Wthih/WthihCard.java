package org.telegram.ui.Wthih;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.util.Random;

/** Draws the pictures for sharing: a detective's evidence board and a medical card of the chat. */
final class WthihCard {

    static final int WIDTH = 1080;
    static final int HEIGHT = 1440;

    private static final int INK = 0xff231b14;
    private static final int RED = 0xffc1121f;
    /** The medical card's footer (temperature and doctor's stamp) starts below this line. */
    private static final int FIELDS_BOTTOM = 1200;

    private final Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(bitmap);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface hand = AndroidUtilities.getTypeface("fonts/wthih_hand.ttf");
    private final Typeface mono = AndroidUtilities.getTypeface("fonts/wthih_mono.ttf");

    private WthihCard() {
    }

    private void box(float l, float t, float r, float b, int color, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(new RectF(l, t, r, b), radius, radius, paint);
    }

    /** Draws text inside a box, shrinking it until it fits. Returns the height used. */
    private float text(String value, float x, float y, float width, float height, float size, int color, Typeface face, boolean center) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setColor(color);
        p.setTextSize(size);
        Layout.Alignment alignment = center ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL;
        StaticLayout layout = new StaticLayout(value, p, (int) width, alignment, 1f, 0, false);
        while (layout.getHeight() > height && p.getTextSize() > 18) {
            p.setTextSize(p.getTextSize() - 2);
            layout = new StaticLayout(value, p, (int) width, alignment, 1f, 0, false);
        }
        canvas.save();
        canvas.clipRect(x, y, x + width, y + height);
        canvas.translate(x, y);
        layout.draw(canvas);
        canvas.restore();
        return Math.min(height, layout.getHeight());
    }

    private void stamp(String value, float cx, float cy, float angle) {
        paint.setTypeface(mono);
        paint.setTextSize(46);
        paint.setTextAlign(Paint.Align.CENTER);
        float half = paint.measureText(value) / 2 + 28;
        canvas.save();
        canvas.rotate(angle, cx, cy);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(8);
        paint.setColor(0xd0c1121f);
        canvas.drawRoundRect(new RectF(cx - half, cy - 48, cx + half, cy + 40), 12, 12, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawText(value, cx, cy + 14, paint);
        canvas.restore();
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void noise(int count, int color, int maxRadius) {
        Random random = new Random(7);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < count; i++) {
            paint.setColor(color);
            paint.setAlpha(20 + random.nextInt(60));
            canvas.drawCircle(random.nextInt(WIDTH), random.nextInt(HEIGHT), 1 + random.nextInt(maxRadius), paint);
        }
    }

    static Bitmap board(JSONObject report, int count) {
        WthihCard c = new WthihCard();
        c.drawBoard(report, count);
        return c.bitmap;
    }

    private void drawBoard(JSONObject report, int count) {
        JSONObject card = report.optJSONObject("card");
        int chaos = report.optInt("chaos", 1);
        canvas.drawColor(0xffb98552);
        noise(5200, 0xff5b3716, 4);
        noise(2600, 0xffffe2b8, 3);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(34);
        paint.setColor(0xff5a3a20);
        canvas.drawRect(17, 17, WIDTH - 17, HEIGHT - 17, paint);

        box(150, 66, 930, 196, 0xfff4ecd8, 6);
        text("ДЕЛО О БАРДАКЕ", 170, 80, 740, 68, 52, INK, mono, true);
        text("WHAT THE HELL IS HERE?", 170, 148, 740, 40, 28, RED, mono, true);

        JSONArray nodes = card.optJSONArray("nodes");
        int n = nodes == null ? 0 : Math.min(5, nodes.length());
        float[][] at = {{285, 370}, {795, 405}, {540, 650}, {285, 905}, {795, 930}};
        float[] tilt = {-4, 3, -2, 3, -3};

        JSONArray links = card.optJSONArray("links");
        for (int i = 0; links != null && i < links.length(); i++) {
            JSONObject link = links.optJSONObject(i);
            int a = link.optInt("from"), b = link.optInt("to");
            if (a < n && b < n) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6);
                paint.setColor(RED);
                canvas.drawLine(at[a][0], at[a][1] - 90, at[b][0], at[b][1] - 90, paint);
            }
        }

        for (int i = 0; i < n; i++) {
            JSONObject node = nodes.optJSONObject(i);
            float x = at[i][0], y = at[i][1];
            canvas.save();
            canvas.rotate(tilt[i], x, y);
            box(x - 192, y - 106, x + 204, y + 122, 0x40000000, 4);
            box(x - 200, y - 115, x + 196, y + 113, 0xfffdf8ea, 4);
            float used = text(node.optString("title"), x - 180, y - 88, 356, 66, 52, INK, hand, true);
            text(node.optString("note"), x - 180, y - 84 + used, 356, 188 - used, 40, 0xff4a3b2c, hand, true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(RED);
            canvas.drawCircle(x, y - 103, 17, paint);
            paint.setColor(0x80ffffff);
            canvas.drawCircle(x - 5, y - 108, 6, paint);
            canvas.restore();
        }

        // Thread labels go on top of the cards so they stay readable.
        for (int i = 0; links != null && i < links.length(); i++) {
            JSONObject link = links.optJSONObject(i);
            int a = link.optInt("from"), b = link.optInt("to");
            String label = link.optString("label");
            if (a >= n || b >= n || label.isEmpty()) {
                continue;
            }
            float share = 0.42f + 0.04f * (i % 4);
            float x = at[a][0] + (at[b][0] - at[a][0]) * share;
            float y = at[a][1] - 90 + (at[b][1] - at[a][1]) * share;
            paint.setTypeface(mono);
            paint.setTextSize(24);
            float half = Math.min(150, paint.measureText(label) / 2 + 14);
            box(x - half, y - 24, x + half, y + 20, RED, 6);
            text(label, x - half + 6, y - 19, half * 2 - 12, 36, 24, 0xffffffff, mono, true);
        }

        canvas.save();
        canvas.rotate(-2, 440, 1190);
        box(98, 1070, 808, 1334, 0x40000000, 2);
        box(90, 1060, 800, 1324, 0xffffe66d, 2);
        text(card.optString("headline"), 120, 1085, 650, 190, 74, INK, hand, true);
        canvas.restore();

        stamp("БАРДАК " + chaos + "/10", 815, 1345, -11);
        text("сообщений в деле: " + count, 70, 1368, 480, 34, 26, 0xfffdf8ea, mono, false);
    }

    static Bitmap medical(JSONObject report, String patient, int count) {
        WthihCard c = new WthihCard();
        c.drawMedical(report, patient, count);
        return c.bitmap;
    }

    private float measure(String value, int width, float size) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(hand);
        p.setTextSize(size);
        return new StaticLayout(value, p, width, Layout.Alignment.ALIGN_NORMAL, 1f, 0, false).getHeight();
    }

    private float field(String label, String value, float y, float maxHeight, float size, int color) {
        text(label, 80, y, 920, 40, 28, 0xff6b7c8c, mono, false);
        float used = text(value, 80, y + 36, 920, maxHeight, size, color, hand, false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(0x556b7c8c);
        canvas.drawLine(80, y + used + 46, 1000, y + used + 46, paint);
        return y + used + 66;
    }

    private void drawMedical(JSONObject report, String patient, int count) {
        JSONObject card = report.optJSONObject("card");
        int chaos = report.optInt("chaos", 1);
        int blue = 0xff1d3f8f;
        canvas.drawColor(0xfffbf8ef);
        noise(2500, 0xff8a7a5a, 2);
        box(40, 40, 1040, 48, 0xff2a6f97, 0);
        text("Поликлиника «What the hell is here?»", 80, 74, 920, 40, 28, 0xff6b7c8c, mono, true);
        text("МЕДИЦИНСКАЯ КАРТА ЧАТА", 60, 122, 960, 74, 54, INK, mono, true);

        String[] labels = {"ПАЦИЕНТ", "ЖАЛОБЫ", "АНАМНЕЗ", "ДИАГНОЗ", "НАЗНАЧЕНИЕ"};
        String[] values = {patient + " · сообщений: " + count, card.optString("complaints"),
                report.optString("summary"), card.optString("diagnosis"), card.optString("prescription")};
        float[] sizes = {54, 48, 48, 62, 48};
        int[] colors = {blue, blue, blue, RED, blue};

        // All five fields share one scale, so that together they end above the footer with the stamp.
        float room = FIELDS_BOTTOM - 222 - 4 * 66 - 46;
        float scale = 1f;
        while (scale > 0.5f) {
            float total = 0;
            for (int i = 0; i < values.length; i++) {
                total += measure(values[i], 920, sizes[i] * scale);
            }
            if (total <= room) {
                break;
            }
            scale -= 0.02f;
        }

        float y = 222;
        for (int i = 0; i < values.length; i++) {
            y = field(labels[i], values[i], y, Math.max(40, FIELDS_BOTTOM - y - 46), sizes[i] * scale, colors[i]);
        }

        text("ТЕМПЕРАТУРА БАРДАКА " + chaos + "/10", 80, 1270, 640, 40, 28, INK, mono, false);
        for (int i = 0; i < 10; i++) {
            box(80 + i * 62, 1318, 80 + i * 62 + 52, 1356, i < chaos ? RED : 0x226b7c8c, 8);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(7);
        paint.setColor(0xc02a4fb0);
        canvas.drawCircle(890, 1318, 96, paint);
        paint.setStrokeWidth(3);
        canvas.drawCircle(890, 1318, 77, paint);
        canvas.save();
        canvas.rotate(-14, 890, 1318);
        text("ВРАЧ\nБАРДАКОЛОГ", 805, 1288, 170, 70, 22, 0xd02a4fb0, mono, true);
        canvas.restore();
    }
}
