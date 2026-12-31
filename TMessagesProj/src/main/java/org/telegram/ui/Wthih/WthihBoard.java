package org.telegram.ui.Wthih;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The evidence board, 1080x1440. It can be drawn at any moment of its assembly (seconds from the start),
 * and {@link #DONE} gives the finished picture.
 */
final class WthihBoard {

    static final float DONE = 1000f;

    /** How much the threads sag under snow, 0..1. */
    float sag;

    private static final int INK = 0xff231b14;
    private static final int RED = 0xffc1121f;
    private static final float CARD_W = 396, CARD_H = 228;
    private static final float[][][] PLACES = {
            {},
            {{540, 430}},
            {{300, 370}, {780, 640}},
            {{285, 355}, {795, 455}, {390, 720}},
            {{285, 340}, {795, 400}, {285, 670}, {795, 740}},
            {{285, 340}, {795, 375}, {540, 625}, {285, 885}, {795, 905}},
    };
    private static final float[] TILT = {-4, 3, -2, 3, -3};

    private final Typeface hand = AndroidUtilities.getTypeface("fonts/wthih_hand.ttf");
    private final Typeface mono = AndroidUtilities.getTypeface("fonts/wthih_mono.ttf");
    private final Typeface gothic = AndroidUtilities.getTypeface("fonts/wthih_gothic.ttf");
    private final Typeface marck = AndroidUtilities.getTypeface("fonts/wthih_marck.ttf");
    private final Typeface distressed = AndroidUtilities.getTypeface("fonts/wthih_stamp.ttf");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Bitmap cork = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888);

    private final int count;
    private final int chaos;
    private final String headline;
    private final JSONArray nodes;
    private final int n;
    private final List<int[]> links = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final List<RectF> labelBoxes = new ArrayList<>();
    private final JSONArray awards;
    private final float awardsTop, awardsHeight;

    WthihBoard(JSONObject report, int count) {
        this.count = count;
        JSONObject card = report.optJSONObject("card");
        if (card == null) {
            card = new JSONObject();
        }
        chaos = report.optInt("chaos", 1);
        headline = card.optString("headline");
        nodes = card.optJSONArray("nodes");
        n = nodes == null ? 0 : Math.min(5, nodes.length());
        JSONArray source = card.optJSONArray("links");
        for (int i = 0; source != null && i < source.length(); i++) {
            JSONObject link = source.optJSONObject(i);
            int a = link.optInt("from"), b = link.optInt("to");
            if (a >= 0 && b >= 0 && a < n && b < n && a != b) {
                links.add(new int[]{a, b});
                labels.add(link.optString("label"));
            }
        }
        placeLabels();

        // Nominations fill whatever room is left between the cards and the sticky note.
        float lowest = 230;
        for (int i = 0; i < n; i++) {
            lowest = Math.max(lowest, PLACES[n][i][1] + CARD_H / 2);
        }
        for (RectF box : labelBoxes) {
            if (box != null) {
                lowest = Math.max(lowest, box.bottom);
            }
        }
        JSONArray list = card.optJSONArray("awards");
        float room = 1040 - (lowest + 28);
        awards = list != null && list.length() > 0 && room >= 118 ? list : null;
        awardsHeight = Math.min(200, room);
        awardsTop = lowest + 28 + (room - awardsHeight) / 2;

        drawCork();
    }

    private void drawCork() {
        Canvas canvas = new Canvas(cork);
        canvas.drawColor(0xffb98552);
        Random random = new Random(7);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 7800; i++) {
            paint.setColor(i < 5200 ? 0xff5b3716 : 0xffffe2b8);
            paint.setAlpha(20 + random.nextInt(60));
            canvas.drawCircle(random.nextInt(1080), random.nextInt(1440), 1 + random.nextInt(i < 5200 ? 4 : 3), paint);
        }
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(34);
        paint.setColor(0xff5a3a20);
        canvas.drawRect(17, 17, 1063, 1423, paint);
    }

    private float pinX(int i) {
        return PLACES[n][i][0];
    }

    private float pinY(int i) {
        return PLACES[n][i][1] - CARD_H / 2 + 14;
    }

    private RectF cardBox(int i) {
        float x = PLACES[n][i][0], y = PLACES[n][i][1];
        return new RectF(x - CARD_W / 2 - 10, y - CARD_H / 2 - 16, x + CARD_W / 2 + 10, y + CARD_H / 2 + 10);
    }

    private static boolean overlap(RectF a, RectF b) {
        return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
    }

    /** Each thread label gets the free spot closest to its own thread, so it never hides a card. */
    private void placeLabels() {
        paint.setTypeface(mono);
        paint.setTextSize(24);
        for (int i = 0; i < links.size(); i++) {
            String label = labels.get(i);
            if (label.isEmpty()) {
                labelBoxes.add(null);
                continue;
            }
            float width = Math.min(250, paint.measureText(label) + 30);
            int a = links.get(i)[0], b = links.get(i)[1];
            float mx = (pinX(a) + pinX(b)) / 2, my = (pinY(a) + pinY(b)) / 2;
            RectF best = null;
            float bestDistance = Float.MAX_VALUE;
            for (float y = 224; y <= 1000; y += 6) {
                for (float x = 44 + width / 2; x <= 1036 - width / 2; x += 8) {
                    // Mostly "how far from my thread", a little "how far from its middle".
                    float ux = pinX(b) - pinX(a), uy = pinY(b) - pinY(a);
                    float along = Math.max(0.15f, Math.min(0.85f, ((x - pinX(a)) * ux + (y - pinY(a)) * uy) / (ux * ux + uy * uy)));
                    float dx = x - pinX(a) - ux * along, dy = y - pinY(a) - uy * along;
                    float distance = dx * dx + dy * dy + 0.08f * ((x - mx) * (x - mx) + (y - my) * (y - my));
                    if (distance >= bestDistance) {
                        continue;
                    }
                    RectF box = new RectF(x - width / 2, y - 23, x + width / 2, y + 23);
                    boolean free = true;
                    for (int k = 0; free && k < n; k++) {
                        free = !overlap(box, cardBox(k));
                    }
                    for (int k = 0; free && k < labelBoxes.size(); k++) {
                        free = labelBoxes.get(k) == null || !overlap(box, labelBoxes.get(k));
                    }
                    if (free) {
                        best = box;
                        bestDistance = distance;
                    }
                }
            }
            labelBoxes.add(best);
        }
    }

    // Timeline of the assembly, in seconds.

    private float nodeStart(int i) {
        return 0.25f + 0.24f * i;
    }

    private float linkStart(int i) {
        return nodeStart(n) + 0.05f + 0.16f * i;
    }

    private float awardsStart() {
        return linkStart(links.size()) + 0.2f;
    }

    private float stickyStart() {
        return awardsStart() + (awards == null ? 0 : 0.35f);
    }

    float stampTime() {
        return stickyStart() + 0.55f;
    }

    float duration() {
        return stampTime() + 0.9f;
    }

    private static float progress(float t, float start, float length) {
        return Math.max(0, Math.min(1, (t - start) / length));
    }

    /** Falls onto the board: starts bigger and settles with a small bounce. */
    private static float drop(float p) {
        return p >= 1 ? 1 : 1 + 0.45f * (1 - p) * (1 - p) - 0.04f * (float) Math.sin(p * Math.PI);
    }

    private void box(Canvas canvas, float l, float t, float r, float b, int color, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(new RectF(l, t, r, b), radius, radius, paint);
    }

    /** Text inside a box, shrunk until it fits. Returns the height used. */
    private float text(Canvas canvas, String value, float x, float y, float width, float height, float size, int color, Typeface face) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setColor(color);
        p.setTextSize(size);
        StaticLayout layout = new StaticLayout(value, p, (int) width, Layout.Alignment.ALIGN_CENTER, 1f, 0, false);
        // Shrink until the block fits and no word has to be split.
        float longest = 0;
        for (String word : value.split("\\s+")) {
            longest = Math.max(longest, p.measureText(word) / size);
        }
        while ((layout.getHeight() > height || longest * p.getTextSize() > width) && p.getTextSize() > 16) {
            p.setTextSize(p.getTextSize() - 2);
            layout = new StaticLayout(value, p, (int) width, Layout.Alignment.ALIGN_CENTER, 1f, 0, false);
        }
        canvas.save();
        canvas.clipRect(x, y, x + width, y + height);
        canvas.translate(x, y);
        layout.draw(canvas);
        canvas.restore();
        return Math.min(height, layout.getHeight());
    }

    /** {left, right, top} of everything snow can settle on once the board is assembled. */
    float[][] tops() {
        float[][] tops = new float[n + 2][];
        tops[0] = new float[]{150, 930, 56};
        tops[1] = new float[]{100, 790, 1062};
        for (int i = 0; i < n; i++) {
            float x = PLACES[n][i][0], y = PLACES[n][i][1];
            tops[i + 2] = new float[]{x - CARD_W / 2 + 12, x + CARD_W / 2 - 12, y - CARD_H / 2 - 2};
        }
        return tops;
    }

    void draw(Canvas canvas, float t) {
        canvas.drawBitmap(cork, 0, 0, null);

        if (t > 0) {
            canvas.save();
            canvas.scale(drop(progress(t, 0, 0.3f)), drop(progress(t, 0, 0.3f)), 540, 131);
            box(canvas, 150, 52, 930, 212, 0xfff4ecd8, 6);
            text(canvas, "ДЕЛО О БАРДАКЕ", 165, 62, 750, 76, 56, INK, distressed);
            text(canvas, "What the hell is here?", 165, 134, 750, 70, 48, RED, gothic);
            canvas.restore();
        }

        // Threads hang under the cards and run through their labels.
        for (int i = 0; i < links.size(); i++) {
            float p = progress(t, linkStart(i), 0.35f);
            if (p <= 0) {
                continue;
            }
            int a = links.get(i)[0], b = links.get(i)[1];
            RectF label = labelBoxes.get(i);
            float ax = pinX(a), ay = pinY(a), bx = pinX(b), by = pinY(b);
            float cx = label == null ? (ax + bx) / 2 : 2 * label.centerX() - (ax + bx) / 2;
            float cy = label == null ? (ay + by) / 2 + 40 : 2 * label.centerY() - (ay + by) / 2;
            cy += sag * 30;
            Path thread = new Path();
            thread.moveTo(ax, ay);
            // The first part of the curve, so that the thread grows from one pin to the other.
            thread.quadTo(ax + (cx - ax) * p, ay + (cy - ay) * p,
                    (1 - p) * (1 - p) * ax + 2 * p * (1 - p) * cx + p * p * bx,
                    (1 - p) * (1 - p) * ay + 2 * p * (1 - p) * cy + p * p * by);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            paint.setColor(RED);
            canvas.drawPath(thread, paint);
        }

        for (int i = 0; i < n; i++) {
            float p = progress(t, nodeStart(i), 0.28f);
            if (p <= 0) {
                continue;
            }
            JSONObject node = nodes.optJSONObject(i);
            float x = PLACES[n][i][0], y = PLACES[n][i][1];
            float left = x - CARD_W / 2, top = y - CARD_H / 2;
            canvas.save();
            canvas.scale(drop(p), drop(p), x, y);
            canvas.rotate(TILT[i], x, y);
            box(canvas, left + 8, top + 9, left + CARD_W + 8, top + CARD_H + 9, 0x40000000, 4);
            box(canvas, left, top, left + CARD_W, top + CARD_H, 0xfffdf8ea, 4);
            float used = text(canvas, node.optString("title"), left + 16, top + 30, CARD_W - 32, 70, 50, INK, marck);
            text(canvas, node.optString("note"), left + 18, top + 34 + used, CARD_W - 36, CARD_H - 44 - used, 40, 0xff4a3b2c, hand);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(RED);
            canvas.drawCircle(x, top + 14, 17, paint);
            paint.setColor(0x80ffffff);
            canvas.drawCircle(x - 5, top + 9, 6, paint);
            canvas.restore();
        }

        for (int i = 0; i < links.size(); i++) {
            RectF label = labelBoxes.get(i);
            if (label == null || t < linkStart(i) + 0.25f) {
                continue;
            }
            float low = sag * 9;
            box(canvas, label.left, label.top + low, label.right, label.bottom + low, RED, 8);
            text(canvas, labels.get(i), label.left + 6, label.top + 7 + low, label.width() - 12, 34, 24, 0xffffffff, mono);
        }

        if (awards != null && progress(t, awardsStart(), 0.3f) > 0) {
            int shown = Math.min(3, awards.length());
            float width = 980f / 3 - 12;
            float start = 540 - (shown * (width + 12) - 12) / 2;
            float scale = drop(progress(t, awardsStart(), 0.3f));
            for (int i = 0; i < shown; i++) {
                JSONObject award = awards.optJSONObject(i);
                float left = start + i * (width + 12), top = awardsTop, bottom = awardsTop + awardsHeight;
                canvas.save();
                canvas.scale(scale, scale, left + width / 2, (top + bottom) / 2);
                canvas.rotate(i == 1 ? 1.5f : -1.5f, left + width / 2, (top + bottom) / 2);
                box(canvas, left, top, left + width, bottom, 0xff2b1d12, 14);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4);
                paint.setColor(0xffe0b65a);
                canvas.drawRoundRect(new RectF(left + 8, top + 8, left + width - 8, bottom - 8), 9, 9, paint);
                float h = awardsHeight - 22;
                float y = top + 11;
                y += text(canvas, award.optString("title"), left + 16, y, width - 32, h * 0.42f, 30, 0xffe0b65a, distressed);
                y += text(canvas, award.optString("name"), left + 16, y, width - 32, h * 0.30f, 34, 0xfffdf8ea, marck);
                text(canvas, award.optString("reason"), left + 16, y, width - 32, bottom - 12 - y, 28, 0xffcdbb9d, hand);
                canvas.restore();
            }
        }

        float sticky = progress(t, stickyStart(), 0.3f);
        if (sticky > 0) {
            canvas.save();
            canvas.scale(drop(sticky), drop(sticky), 445, 1192);
            canvas.rotate(-2, 445, 1192);
            box(canvas, 98, 1070, 808, 1334, 0x40000000, 2);
            box(canvas, 90, 1060, 800, 1324, 0xffffe66d, 2);
            text(canvas, headline, 120, 1082, 650, 162, 68, INK, marck);
            canvas.restore();
            text(canvas, "сообщений в деле: " + count, 50, 1366, 480, 40, 26, 0xfffdf8ea, mono);
        }

        float stamp = progress(t, stampTime(), 0.18f);
        if (stamp > 0) {
            float scale = 1 + 1.6f * (1 - stamp) * (1 - stamp);
            canvas.save();
            canvas.scale(scale, scale, 810, 1320);
            canvas.rotate(-10, 810, 1320);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(0xe0c1121f);
            canvas.drawRoundRect(new RectF(625, 1272, 995, 1364), 12, 12, paint);
            text(canvas, "БАРДАК " + chaos + "/10", 630, 1288, 360, 66, 50, RED, distressed);
            canvas.restore();
        }
    }
}
