package org.telegram.ui.Wthih;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Random;

/** Winter drawings: frost, the little detective, his trail, ice on the chaos meter and snow on the board. */
final class WthihWinter {

    private static final int INK = 0xff231b14;
    private static final int RED = 0xffc1121f;
    private static final int ICE = 0xd9cfe8f6;
    private static final int SNOW = 0xfff7fbff;

    /** How the detective stands. */
    static final int WALK = 0, LOOK = 1, WARM = 2;

    private WthihWinter() {
    }

    private static void fill(Paint paint, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private static void stroke(Paint paint, int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    // Frost.

    /** Ice ferns growing inwards from the edges of a w x h pane. */
    static void crystals(Canvas canvas, Paint paint, float w, float h) {
        Random random = new Random(5);
        int perSide = 11;
        for (int side = 0; side < 4; side++) {
            for (int i = 0; i < perSide; i++) {
                float along = (i + random.nextFloat()) / perSide;
                float x = side < 2 ? along * w : side == 2 ? 0 : w;
                float y = side < 2 ? (side == 0 ? 0 : h) : along * h;
                float angle = side == 0 ? 90 : side == 1 ? 270 : side == 2 ? 0 : 180;
                fern(canvas, paint, random, x, y, angle + random.nextFloat() * 60 - 30,
                        Math.min(w, h) * (0.10f + 0.22f * random.nextFloat()), Math.max(1.2f, w / 220), 2);
            }
        }
        for (int i = 0; i < 260; i++) {
            fill(paint, 0xb0ffffff);
            canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h, w / 700 + random.nextFloat() * w / 260, paint);
        }
    }

    private static void fern(Canvas canvas, Paint paint, Random random, float x, float y, float angle, float length, float width, int depth) {
        double a = Math.toRadians(angle);
        float ex = x + length * (float) Math.cos(a), ey = y + length * (float) Math.sin(a);
        stroke(paint, depth == 2 ? 0xe6ffffff : 0xbfffffff, width);
        canvas.drawLine(x, y, ex, ey, paint);
        if (depth == 0) {
            return;
        }
        for (int i = 1; i <= 3; i++) {
            float at = i / 4f + random.nextFloat() * 0.1f;
            float bx = x + (ex - x) * at, by = y + (ey - y) * at;
            float side = length * 0.42f * (1 - at * 0.6f);
            fern(canvas, paint, random, bx, by, angle - 55, side, width * 0.65f, depth - 1);
            fern(canvas, paint, random, bx, by, angle + 55, side, width * 0.65f, depth - 1);
        }
    }

    // The detective, about 100 units tall, feet at (x, ground), facing dir (1 right, -1 left).

    static void detective(Canvas canvas, Paint paint, float x, float ground, float scale, int dir, int pose, float t) {
        canvas.save();
        canvas.translate(x, ground);
        canvas.scale(scale * dir, scale);
        float step = pose == WALK ? (float) Math.sin(t * 7) : 0;
        float bob = pose == WALK ? -Math.abs((float) Math.cos(t * 7)) * 2.5f : 0;
        stroke(paint, INK, 7);
        canvas.drawLine(-6, -30 + bob, -6 + step * 12, -2, paint);
        canvas.drawLine(8, -30 + bob, 8 - step * 12, -2, paint);
        fill(paint, INK);
        canvas.drawRoundRect(new RectF(-10 + step * 12, -6, 5 + step * 12, 0), 3, 3, paint);
        canvas.drawRoundRect(new RectF(4 - step * 12, -6, 19 - step * 12, 0), 3, 3, paint);
        canvas.translate(0, bob);

        // The scarf's tail flies behind.
        float wave = (float) Math.sin(t * 5) * (pose == WALK ? 7 : 3);
        Path tail = new Path();
        tail.moveTo(-6, -66);
        tail.quadTo(-26, -70 + wave, -44, -58 - wave);
        stroke(paint, RED, 9);
        canvas.drawPath(tail, paint);

        Path coat = new Path();
        coat.moveTo(-13, -68);
        coat.lineTo(13, -68);
        coat.lineTo(21, -24);
        coat.lineTo(-20, -24);
        coat.close();
        fill(paint, 0xff5b4030);
        canvas.drawPath(coat, paint);
        stroke(paint, 0xff3b2a1f, 2);
        canvas.drawLine(4, -66, 6, -26, paint);
        fill(paint, 0xffe0b65a);
        canvas.drawCircle(10, -52, 2.2f, paint);
        canvas.drawCircle(11, -40, 2.2f, paint);

        fill(paint, 0xffe8b995);
        canvas.drawCircle(2, -79, 12, paint);
        fill(paint, RED);
        canvas.drawRoundRect(new RectF(-13, -71, 15, -62), 4, 4, paint);
        fill(paint, INK);
        canvas.drawCircle(8, -81, 1.8f, paint);
        // Fedora with a red band.
        canvas.drawRoundRect(new RectF(-17, -91, 22, -86), 3, 3, paint);
        canvas.drawRoundRect(new RectF(-10, -106, 14, -89), 7, 7, paint);
        fill(paint, RED);
        canvas.drawRect(-10, -95, 14, -91, paint);
        fill(paint, SNOW);
        canvas.drawRoundRect(new RectF(-7, -108, 9, -104), 3, 3, paint);

        stroke(paint, 0xff4a3426, 8);
        if (pose == LOOK) {
            canvas.drawLine(2, -58, 26, -66, paint);
            fill(paint, 0x66bfe3ff);
            canvas.drawCircle(37, -71, 13, paint);
            stroke(paint, INK, 4);
            canvas.drawCircle(37, -71, 13, paint);
            canvas.drawLine(26, -66, 28, -67, paint);
        } else if (pose == WARM) {
            float rub = (float) Math.sin(t * 16) * 2.5f;
            canvas.drawLine(2, -58, 24, -55, paint);
            fill(paint, 0xffe8b995);
            canvas.drawCircle(27, -55 + rub, 5, paint);
            canvas.drawCircle(27, -55 - rub, 5, paint);
            for (int i = 0; i < 3; i++) {
                float p = (t * 0.8f + i / 3f) % 1;
                fill(paint, ((int) (150 * (1 - p)) << 24) | 0xffffff);
                canvas.drawCircle(20 + p * 26, -78 - p * 12, 3 + p * 6, paint);
            }
        } else {
            canvas.drawLine(2, -58, 8 - step * 11, -38, paint);
        }
        canvas.restore();
    }

    static void footprint(Canvas canvas, Paint paint, float x, float y, float scale, int alpha) {
        fill(paint, (alpha << 24) | 0x6f8aa8);
        canvas.drawRoundRect(new RectF(x - 7 * scale, y - 3 * scale, x + 7 * scale, y + 3 * scale), 3 * scale, 3 * scale, paint);
    }

    /**
     * The search while the analysis runs, 1080x300: the detective follows his own trail from drift to drift
     * and digs one clue out of each. walked is how far he got, 0..1; found how many clues are out.
     */
    static void trail(Canvas canvas, Paint paint, float walked, int found, int drifts, boolean digging, float t) {
        fill(paint, 0xffdcebf7);
        canvas.drawRoundRect(new RectF(0, 0, 1080, 300), 30, 30, paint);
        for (int i = 0; i < 40; i++) {
            float y = (i * 71 + t * (18 + i % 5 * 7)) % 290;
            float x = (i * 137 + 14 * (float) Math.sin(t + i)) % 1070;
            fill(paint, SNOW);
            canvas.drawCircle(x, y, 3 + i % 3, paint);
        }
        fill(paint, SNOW);
        canvas.drawRoundRect(new RectF(0, 232, 1080, 300), 30, 30, paint);

        float x = 90 + walked * 880;
        for (float f = 60; f < x - 40; f += 44) {
            footprint(canvas, paint, f, 248 + ((int) (f / 44) % 2) * 14, 1.4f, 190);
        }
        for (int i = 0; i < drifts; i++) {
            float dx = 90 + (i + 1) * 880f / drifts;
            fill(paint, 0xffffffff);
            canvas.drawCircle(dx - 26, 250, 30, paint);
            canvas.drawCircle(dx + 6, 240, 40, paint);
            canvas.drawCircle(dx + 40, 254, 24, paint);
            if (i < found) {
                canvas.save();
                canvas.rotate(i % 2 == 0 ? -7 : 8, dx, 150);
                fill(paint, 0xfffbf5e6);
                canvas.drawRoundRect(new RectF(dx - 42, 100, dx + 42, 196), 6, 6, paint);
                stroke(paint, INK, 3);
                for (int line = 0; line < 3; line++) {
                    canvas.drawLine(dx - 28, 135 + line * 18, dx + 28 - line * 8, 135 + line * 18, paint);
                }
                fill(paint, RED);
                canvas.drawCircle(dx, 108, 10, paint);
                canvas.restore();
            }
        }
        detective(canvas, paint, x, 252, 1.7f, 1, digging ? LOOK : WALK, t);
    }

    // The chaos meter in winter; same 1080x640 coordinates as the gauge.

    static void gaugeIce(Canvas canvas, Paint paint, int level, float t) {
        float cx = 540, cy = 450;
        float melt = clamp((level - 1) / 9f) * clamp((t - 1.2f) / 2.5f);
        for (int i = 1; i < 10; i++) {
            double a = Math.toRadians(180 + 18 * i);
            float x = cx + 357 * (float) Math.cos(a), y = cy + 357 * (float) Math.sin(a);
            float length = (30 + (i * 37) % 34) * (1 - melt * 0.85f);
            Path icicle = new Path();
            icicle.moveTo(x - 11, y - 6);
            icicle.lineTo(x + 11, y - 6);
            icicle.lineTo(x, y + length);
            icicle.close();
            fill(paint, ICE);
            canvas.drawPath(icicle, paint);
            if (level >= 6 && t > 2) {
                float p = (t * 0.9f + i * 0.37f) % 1;
                fill(paint, 0xcc7fb8e6);
                canvas.drawCircle(x, y + length + p * p * 120, 6 * (1 - p * 0.5f), paint);
            }
        }
        if (level <= 3) {
            // Calm: the needle is frozen where it stopped.
            double a = Math.toRadians(180 + 18 * level - 9);
            float grow = clamp((t - 1.2f) / 1.5f);
            for (int i = 0; i < 5; i++) {
                float far = 90 + i * 48;
                float x = cx + far * (float) Math.cos(a), y = cy + far * (float) Math.sin(a);
                fill(paint, 0xb3d6ecfa);
                canvas.drawCircle(x, y, (26 - i * 2) * grow, paint);
                fill(paint, 0xd9ffffff);
                canvas.drawCircle(x - 7, y - 7, 6 * grow, paint);
            }
        } else if (level >= 8 && t > 1.4f) {
            for (int i = 0; i < 9; i++) {
                float p = (t * 0.55f + i / 9f) % 1;
                float x = cx - 70 + (i % 3) * 70 + 22 * (float) Math.sin(p * 6 + i);
                fill(paint, ((int) (110 * (1 - p)) << 24) | 0xffffff);
                canvas.drawCircle(x, cy - 40 - p * 190, 12 + p * 26, paint);
            }
        }
        // The thermometer beside the meter.
        float top = 110, bottom = 440;
        fill(paint, 0xfffbf5e6);
        canvas.drawRoundRect(new RectF(1014, top, 1050, bottom + 20), 18, 18, paint);
        canvas.drawCircle(1032, bottom + 34, 34, paint);
        float high = bottom - (bottom - top - 24) * level / 10f * clamp((t - 0.2f) / 1.2f);
        fill(paint, level <= 3 ? 0xff4a8fd0 : RED);
        canvas.drawRoundRect(new RectF(1022, high, 1042, bottom + 24), 10, 10, paint);
        canvas.drawCircle(1032, bottom + 34, 24, paint);
        stroke(paint, INK, 4);
        for (int i = 1; i <= 10; i++) {
            float y = bottom - (bottom - top - 24) * i / 10f;
            canvas.drawLine(1002, y, 1012, y, paint);
        }
    }

    // Snow on the evidence board.

    /**
     * Flakes over the board, caps of snow on the cards and, right after a shake, the caps falling down.
     * tops holds {left, right, top} of every card; amount is how much has settled, 0..1.
     */
    static void boardSnow(Canvas canvas, Paint paint, float[][] tops, float amount, float sinceShake, float t) {
        for (int i = 0; i < 90; i++) {
            float y = (i * 173 + t * (60 + i % 7 * 22)) % 1440;
            float x = (i * 131 + 26 * (float) Math.sin(t * 1.3f + i)) % 1080;
            fill(paint, 0xd0ffffff);
            canvas.drawCircle(x, y, 3 + i % 4, paint);
        }
        for (int k = 0; k < tops.length; k++) {
            float left = tops[k][0], right = tops[k][1], top = tops[k][2];
            int lumps = (int) ((right - left) / 30);
            for (int i = 0; i <= lumps; i++) {
                float x = left + (right - left) * i / Math.max(1, lumps);
                float size = 8 + (i * 29 + k * 13) % 11;
                // A heap lying on the edge; the pin in the middle of a card stays visible.
                if (amount > 0 && Math.abs(x - (left + right) / 2) > 30) {
                    fill(paint, SNOW);
                    canvas.drawRoundRect(new RectF(x - size * 1.3f, top - size * amount, x + size * 1.3f, top + 5 * amount),
                            size, size * amount, paint);
                }
                if (sinceShake >= 0 && sinceShake < 1.4f) {
                    float fall = sinceShake * sinceShake * (700 + (i * 53) % 400);
                    fill(paint, ((int) (255 * (1 - sinceShake / 1.4f)) << 24) | 0xf7fbff);
                    canvas.drawCircle(x + (i % 5 - 2) * 70 * sinceShake, top + fall, size * 0.8f, paint);
                }
            }
        }
    }
}
