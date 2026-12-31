package org.telegram.ui.Wthih;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Random;

/** Winter drawings: frost, ice on the chaos meter and snow on the evidence board. */
final class WthihWinter {

    private static final int ICE = 0xd9d4ecfa;
    private static final int SNOW = 0xfffbfdff;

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

    /** Ice ferns growing inwards from the edges of a w x h pane, thickest in the corners. */
    static void crystals(Canvas canvas, Paint paint, float w, float h) {
        Random random = new Random(5);
        float unit = Math.min(w, h);
        paint.setStrokeCap(Paint.Cap.ROUND);
        // Big ferns fanning out of every corner.
        for (int corner = 0; corner < 4; corner++) {
            float x = corner % 2 == 0 ? 0 : w, y = corner < 2 ? 0 : h;
            float base = corner == 0 ? 0 : corner == 1 ? 90 : corner == 3 ? 180 : 270;
            for (int i = 0; i < 7; i++) {
                fern(canvas, paint, random, x, y, base + 6 + i * 13 + random.nextFloat() * 8,
                        unit * (0.2f + 0.25f * random.nextFloat()), unit / 210, 3);
            }
        }
        // Smaller ones along the edges, spaced by the pane's size so that long edges get more.
        int across = (int) (w / (unit * 0.09f)), down = (int) (h / (unit * 0.09f));
        for (int i = 0; i < 2 * (across + down); i++) {
            int side = i < across ? 0 : i < 2 * across ? 1 : i < 2 * across + down ? 2 : 3;
            float along = random.nextFloat();
            float x = side < 2 ? along * w : side == 2 ? 0 : w;
            float y = side < 2 ? (side == 0 ? 0 : h) : along * h;
            float angle = side == 0 ? 90 : side == 1 ? 270 : side == 2 ? 0 : 180;
            fern(canvas, paint, random, x, y, angle + random.nextFloat() * 100 - 50,
                    unit * (0.03f + 0.11f * random.nextFloat()), unit / 420, 2);
        }
        // Grain of tiny ice.
        for (int i = 0; i < 2600; i++) {
            fill(paint, i % 3 == 0 ? 0xc0ffffff : 0x60ffffff);
            canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h, unit / 1400 + random.nextFloat() * unit / 520, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** A curved stem with side needles, each of which branches again. */
    private static void fern(Canvas canvas, Paint paint, Random random, float x, float y, float angle, float length, float width, int depth) {
        float bend = random.nextFloat() * 36 - 18;
        int pieces = depth >= 2 ? 6 : 3;
        float px = x, py = y;
        for (int i = 1; i <= pieces; i++) {
            double a = Math.toRadians(angle + bend * i / pieces);
            float nx = px + length / pieces * (float) Math.cos(a), ny = py + length / pieces * (float) Math.sin(a);
            float thick = width * (1 - 0.7f * i / pieces);
            stroke(paint, depth >= 2 ? 0xf0ffffff : 0xb0ffffff, Math.max(0.8f, thick));
            canvas.drawLine(px, py, nx, ny, paint);
            if (depth > 1 && i < pieces) {
                float side = length * 0.34f * (1 - (float) i / pieces);
                float turn = angle + bend * i / pieces;
                fern(canvas, paint, random, nx, ny, turn - 52, side, thick * 0.7f, depth - 1);
                fern(canvas, paint, random, nx, ny, turn + 52, side, thick * 0.7f, depth - 1);
            }
            px = nx;
            py = ny;
        }
    }

    // The chaos meter in winter; same 1080x640 coordinates as the gauge.

    static void gaugeIce(Canvas canvas, Paint paint, int level, float t) {
        float cx = 540, cy = 450;
        float melt = clamp((level - 1) / 9f) * clamp((t - 1.2f) / 2.5f);
        for (int i = 1; i < 10; i++) {
            double a = Math.toRadians(180 + 18 * i);
            float x = cx + 357 * (float) Math.cos(a), y = cy + 357 * (float) Math.sin(a);
            float length = (46 + (i * 37) % 40) * (1 - melt * 0.75f);
            Path icicle = new Path();
            icicle.moveTo(x - 16, y - 8);
            icicle.quadTo(x - 6, y + length * 0.35f, x, y + length);
            icicle.quadTo(x + 7, y + length * 0.3f, x + 16, y - 8);
            icicle.close();
            fill(paint, ICE);
            canvas.drawPath(icicle, paint);
            stroke(paint, 0xffffffff, 3);
            canvas.drawLine(x - 6, y - 2, x - 2, y + length * 0.55f, paint);
            fill(paint, SNOW);
            canvas.drawCircle(x, y - 8, 13, paint);
            if (level >= 6 && t > 2) {
                float p = (t * 0.9f + i * 0.37f) % 1;
                fill(paint, 0xcc7fb8e6);
                canvas.drawCircle(x, y + length + p * p * 120, 7 * (1 - p * 0.5f), paint);
            }
        }
        if (level <= 3) {
            // Calm: the needle is frozen where it stopped.
            double a = Math.toRadians(180 + 18 * level - 9);
            float grow = clamp((t - 1.2f) / 1.5f);
            if (grow > 0) {
                float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
                // A glaze over the needle with little icicles hanging from it.
                stroke(paint, 0x99d6ecfa, 26 * grow);
                canvas.drawLine(cx + ux * 55, cy + uy * 55, cx + ux * 300, cy + uy * 300, paint);
                stroke(paint, 0xe6ffffff, 5 * grow);
                canvas.drawLine(cx + ux * 60, cy + uy * 60 - 9, cx + ux * 295, cy + uy * 295 - 5, paint);
                for (int i = 0; i < 6; i++) {
                    float far = 85 + i * 38;
                    float x = cx + ux * far, y = cy + uy * far + 6;
                    float length = (22 + (i * 17) % 24) * grow;
                    Path drip = new Path();
                    drip.moveTo(x - 8, y);
                    drip.quadTo(x - 2, y + length * 0.4f, x, y + length);
                    drip.quadTo(x + 3, y + length * 0.35f, x + 8, y);
                    drip.close();
                    fill(paint, ICE);
                    canvas.drawPath(drip, paint);
                }
            }
        } else if (level >= 8 && t > 1.4f) {
            for (int i = 0; i < 9; i++) {
                float p = (t * 0.55f + i / 9f) % 1;
                float x = cx - 70 + (i % 3) * 70 + 22 * (float) Math.sin(p * 6 + i);
                float r = 14 + p * 28;
                // Soft puffs: a faint wide disc around a denser middle.
                fill(paint, ((int) (55 * (1 - p)) << 24) | 0xffffff);
                canvas.drawCircle(x, cy - 40 - p * 190, r * 1.5f, paint);
                fill(paint, ((int) (90 * (1 - p)) << 24) | 0xffffff);
                canvas.drawCircle(x, cy - 40 - p * 190, r, paint);
            }
        }
    }

    // Snow on the evidence board.

    private static float spread(int i, int salt) {
        return (WthihCore.mix(i * 7919 + salt) % 10000) / 10000f;
    }

    /** Snow falling in three depths: many tiny slow flakes far away, a few big soft ones close. */
    private static void flakes(Canvas canvas, Paint paint, float t) {
        int[] count = {70, 40, 16};
        float[] radius = {2.5f, 4.5f, 8}, speed = {45, 80, 135};
        int[] alpha = {0x90, 0xd0, 0xf0};
        for (int layer = 0; layer < 3; layer++) {
            for (int i = 0; i < count[layer]; i++) {
                int id = layer * 100 + i;
                float y = (spread(id, 1) * 1480 + t * speed[layer] * (0.75f + 0.5f * spread(id, 2))) % 1480 - 20;
                float x = spread(id, 3) * 1080 + (8 + layer * 14) * (float) Math.sin(t * (0.6f + spread(id, 4)) + i);
                float r = radius[layer] * (0.75f + 0.5f * spread(id, 5));
                if (layer == 2) {
                    fill(paint, 0x40ffffff);
                    canvas.drawCircle(x, y, r * 1.9f, paint);
                }
                fill(paint, (alpha[layer] << 24) | 0xfbfdff);
                canvas.drawCircle(x, y, r, paint);
            }
        }
    }

    /** A rounded heap lying on an edge from left to right. */
    private static Path drift(float left, float right, float top, float height, int seed) {
        int bumps = Math.max(2, Math.round((right - left) / 70));
        float step = (right - left) / bumps;
        Path path = new Path();
        path.moveTo(left, top + 6);
        float y = top - height * 0.45f;
        path.quadTo(left, y, left + step * 0.3f, y);
        float x = left + step * 0.3f;
        for (int i = 0; i < bumps; i++) {
            float next = i == bumps - 1 ? right - step * 0.3f : x + step;
            float ny = top - height * (i == bumps - 1 ? 0.45f : 0.35f + 0.4f * spread(seed + i, 6));
            path.quadTo((x + next) / 2, Math.min(y, ny) - height * (0.35f + 0.4f * spread(seed + i, 7)), next, ny);
            x = next;
            y = ny;
        }
        path.quadTo(right, y, right, top + 6);
        // The underside hangs a little over the edge.
        path.quadTo((left + right) / 2, top + 6 + height * 0.22f, left, top + 6);
        path.close();
        return path;
    }

    /**
     * Flakes over the board, drifts on the cards and, right after a shake, clumps falling down.
     * tops holds {left, right, top} of every card; amount is how much has settled, 0..1.
     */
    static void boardSnow(Canvas canvas, Paint paint, float[][] tops, float amount, float sinceShake, float t) {
        for (int k = 0; k < tops.length; k++) {
            float left = tops[k][0], right = tops[k][1], top = tops[k][2];
            float middle = (left + right) / 2;
            if (amount > 0.04f) {
                // Two drifts, so that the pin in the middle of a card stays visible.
                for (int side = 0; side < 2; side++) {
                    float from = side == 0 ? left - 6 : middle + 30, to = side == 0 ? middle - 30 : right + 6;
                    float height = (30 + 8 * spread(k * 2 + side, 8)) * amount;
                    canvas.save();
                    canvas.translate(3, 7);
                    fill(paint, 0x50402a18);
                    canvas.drawPath(drift(from, to, top, height, k * 40 + side * 20), paint);
                    canvas.restore();
                    fill(paint, 0xffd8e8f6);
                    canvas.drawPath(drift(from, to, top, height, k * 40 + side * 20), paint);
                    canvas.save();
                    canvas.translate(0, -4 * amount);
                    fill(paint, SNOW);
                    canvas.drawPath(drift(from + 5, to - 5, top, height * 0.85f, k * 40 + side * 20), paint);
                    canvas.restore();
                }
            }
            if (sinceShake >= 0 && sinceShake < 1.5f) {
                float fade = 1 - sinceShake / 1.5f;
                for (int i = 0; i < 9; i++) {
                    int id = k * 30 + i;
                    float x = left + (right - left) * spread(id, 9) + (spread(id, 10) - 0.5f) * 220 * sinceShake;
                    float y = top + sinceShake * sinceShake * (600 + 700 * spread(id, 11)) - 90 * sinceShake * spread(id, 12);
                    float r = 7 + 12 * spread(id, 13);
                    fill(paint, ((int) (255 * fade) << 24) | 0xfbfdff);
                    canvas.drawCircle(x, y, r, paint);
                    canvas.drawCircle(x + r * 0.8f, y + r * 0.3f, r * 0.7f, paint);
                    canvas.drawCircle(x - r * 0.6f, y + r * 0.5f, r * 0.55f, paint);
                }
            }
        }
        flakes(canvas, paint, t);
    }
}
