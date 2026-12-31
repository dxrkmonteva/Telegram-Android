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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The pictures for sharing: a detective's evidence board and a medical card of the chat. */
final class WthihCard {

    static final int WIDTH = 1080;
    static final int HEIGHT = 1440;

    private static final int INK = 0xff231b14;
    private static final int RED = 0xffc1121f;
    /** The medical card's footer (temperature and doctor's stamp) starts below this line. */
    private static final int FIELDS_BOTTOM = 1200;

    private final Bitmap bitmap;
    private final Canvas canvas;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface hand = AndroidUtilities.getTypeface("fonts/wthih_hand.ttf");
    private final Typeface mono = AndroidUtilities.getTypeface("fonts/wthih_mono.ttf");
    private final Typeface gothic = AndroidUtilities.getTypeface("fonts/wthih_gothic.ttf");
    private final Typeface marck = AndroidUtilities.getTypeface("fonts/wthih_marck.ttf");
    private final Typeface distressed = AndroidUtilities.getTypeface("fonts/wthih_stamp.ttf");

    private WthihCard() {
        this(HEIGHT);
    }

    private WthihCard(int height) {
        bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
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

    private void noise(int count, int color, int maxRadius) {
        Random random = new Random(7);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < count; i++) {
            paint.setColor(color);
            paint.setAlpha(20 + random.nextInt(60));
            canvas.drawCircle(random.nextInt(WIDTH), random.nextInt(bitmap.getHeight()), 1 + random.nextInt(maxRadius), paint);
        }
    }

    static Bitmap board(JSONObject report, int count) {
        WthihCard c = new WthihCard();
        new WthihBoard(report, count).draw(c.canvas, WthihBoard.DONE);
        return c.bitmap;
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
        text("What the hell is here?", 80, 58, 920, 62, 46, 0xff2a6f97, gothic, true);
        text("МЕДИЦИНСКАЯ КАРТА ЧАТА", 60, 126, 960, 76, 52, INK, distressed, true);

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
        text("ВРАЧ\nБАРДАКОЛОГ", 805, 1288, 170, 70, 23, 0xd02a4fb0, distressed, true);
        canvas.restore();
    }

    /** One paragraph of a picture whose height follows its text. */
    private static final class Line {
        final String value;
        final float size, gap;
        final int color;
        final Typeface face;

        Line(String value, float size, int color, Typeface face, float gap) {
            this.value = value;
            this.size = size;
            this.color = color;
            this.face = face;
            this.gap = gap;
        }
    }

    private static float height(Line line, float scale) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(line.face);
        p.setTextSize(line.size * scale);
        return new StaticLayout(line.value, p, 920, Layout.Alignment.ALIGN_NORMAL, 1f, 0, false).getHeight() + line.gap * scale;
    }

    /** A sheet of the case file: a heading and paragraphs, between 1440 and 2160 pixels tall. */
    private static Bitmap sheet(String heading, String subtitle, List<Line> lines) {
        float total = 0;
        for (Line line : lines) {
            total += height(line, 1f);
        }
        int top = 250, bottom = 70;
        int size = (int) Math.max(HEIGHT, Math.min(HEIGHT * 3 / 2, top + total + bottom));
        float scale = 1f;
        while (scale > 0.5f && total > size - top - bottom) {
            scale -= 0.02f;
            total = 0;
            for (Line line : lines) {
                total += height(line, scale);
            }
        }
        WthihCard c = new WthihCard(size);
        c.canvas.drawColor(0xfffbf8ef);
        c.noise(2500, 0xff8a7a5a, 2);
        c.box(40, 40, 1040, 48, 0xff2a6f97, 0);
        c.text("What the hell is here?", 80, 58, 920, 62, 46, 0xff2a6f97, c.gothic, true);
        c.text(heading, 60, 126, 960, 76, 52, INK, c.distressed, true);
        c.text(subtitle, 80, 196, 920, 40, 26, 0xff6b7c8c, c.mono, true);
        float y = top;
        for (Line line : lines) {
            float h = height(line, scale);
            c.text(line.value, 80, y, 920, h - line.gap * scale + 4, line.size * scale, line.color, line.face, false);
            y += h;
        }
        return c.bitmap;
    }

    static Bitmap predictions(JSONObject predictions, int year) {
        WthihCard fonts = new WthihCard(1);
        List<Line> lines = new ArrayList<>();
        JSONArray people = predictions.optJSONArray("people");
        for (int i = 0; people != null && i < people.length(); i++) {
            JSONObject person = people.optJSONObject(i);
            lines.add(new Line(person.optString("name"), 40, RED, fonts.marck, 0));
            lines.add(new Line(person.optString("prediction"), 40, 0xff1d3f8f, fonts.hand, 26));
        }
        return sheet("ПРЕДСКАЗАНИЯ " + year, "шуточные, суду не предъявлять", lines);
    }

    static Bitmap year(JSONObject year, int number, String title) {
        WthihCard fonts = new WthihCard(1);
        int blue = 0xff1d3f8f, soft = 0xff6b7c8c;
        List<Line> lines = new ArrayList<>();
        lines.add(new Line("Разборов: " + year.optInt("analyses") + " · сообщений: " + year.optInt("messages")
                + " · средний бардак " + year.optInt("chaos") + "/10", 28, INK, fonts.mono, 30));
        JSONArray people = year.optJSONArray("people");
        String[] places = {"ГЛАВНЫЙ ОБВИНЯЕМЫЙ", "СОУЧАСТНИК", "ПРОХОДИЛ МИМО"};
        for (int i = 0; people != null && i < people.length() && i < places.length; i++) {
            JSONObject person = people.optJSONObject(i);
            lines.add(new Line(places[i], 24, soft, fonts.mono, 0));
            lines.add(new Line(person.optString("name"), i == 0 ? 58 : 42, RED, fonts.marck, 0));
            lines.add(new Line(person.optString("titles").replace("\n", ", "), 34, blue, fonts.hand, 22));
        }
        JSONObject worst = year.optJSONObject("worst");
        JSONObject report = worst == null ? null : worst.optJSONObject("report");
        if (report != null) {
            lines.add(new Line("ХУДШИЙ ДЕНЬ · " + report.optInt("chaos") + "/10", 24, soft, fonts.mono, 4));
            lines.add(new Line(report.optString("summary"), 40, blue, fonts.hand, 22));
        }
        String[][] lists = {{"diagnoses", "ДИАГНОЗЫ ГОДА"}, {"headlines", "ЗАГОЛОВКИ ГОДА"}};
        for (String[] list : lists) {
            JSONArray values = year.optJSONArray(list[0]);
            if (values == null || values.length() == 0) {
                continue;
            }
            lines.add(new Line(list[1], 24, soft, fonts.mono, 4));
            for (int i = 0; i < values.length(); i++) {
                lines.add(new Line("• " + values.optString(i), 38, INK, fonts.hand, i == values.length() - 1 ? 22 : 2));
            }
        }
        return sheet("ДЕЛО ГОДА " + number, title, lines);
    }
}
