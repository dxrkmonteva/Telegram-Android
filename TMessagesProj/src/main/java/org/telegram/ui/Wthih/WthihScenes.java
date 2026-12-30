package org.telegram.ui.Wthih;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;

import org.telegram.messenger.AndroidUtilities;

import java.util.Random;

/** The animations, drawn frame by frame: the quill that writes the title and the "red thread" intro. */
final class WthihScenes {

    private static final int RED = 0xffc1121f;

    private WthihScenes() {
    }

    /** Centred lines of text written by a quill: outlines are traced, then filled. */
    static final class Writing {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Path part = new Path();
        private final float length;
        private final float stroke;

        Writing(Typeface face, float size, float centerX, float[] baselines, String... lines) {
            paint.setTypeface(face);
            paint.setTextSize(size);
            for (int i = 0; i < lines.length; i++) {
                Path line = new Path();
                paint.getTextPath(lines[i], 0, lines[i].length(), centerX - paint.measureText(lines[i]) / 2, baselines[i], line);
                path.addPath(line);
            }
            stroke = Math.max(2, size / 60);
            float total = 0;
            PathMeasure measure = new PathMeasure(path, false);
            do {
                total += measure.getLength();
            } while (measure.nextContour());
            length = total;
        }

        /** progress runs from 0 to 1.25: tracing ends at 1, then the ink fills in. */
        void draw(Canvas canvas, float progress, int color) {
            float left = length * Math.min(1, progress);
            float[] tip = null;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(color);
            PathMeasure measure = new PathMeasure(path, false);
            do {
                float contour = measure.getLength();
                if (left <= 0) {
                    break;
                }
                part.reset();
                measure.getSegment(0, Math.min(left, contour), part, true);
                canvas.drawPath(part, paint);
                if (left < contour) {
                    tip = new float[2];
                    measure.getPosTan(left, tip, null);
                }
                left -= contour;
            } while (measure.nextContour());
            float ink = Math.max(0, Math.min(1, (progress - 0.75f) * 2));
            if (ink > 0) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                paint.setAlpha((int) (ink * (color >>> 24)));
                canvas.drawPath(path, paint);
            }
            if (tip != null && progress < 1) {
                quill(canvas, paint, tip[0], tip[1], paint.getTextSize() / 150f, color);
            }
        }
    }

    /** A feather whose nib touches (x, y). */
    static void quill(Canvas canvas, Paint paint, float x, float y, float scale, int color) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        canvas.rotate(38);
        Path feather = new Path();
        feather.moveTo(0, -55);
        feather.quadTo(-52, -120, -8, -235);
        feather.quadTo(20, -205, 30, -170);
        feather.quadTo(22, -168, 14, -160);
        feather.quadTo(38, -150, 34, -120);
        feather.quadTo(26, -80, 0, -55);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd9dbe2);
        canvas.drawPath(feather, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5);
        paint.setColor(0xff8d8f9c);
        Path shaft = new Path();
        shaft.moveTo(0, -4);
        shaft.quadTo(6, -90, -6, -225);
        canvas.drawPath(shaft, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffe0b65a);
        Path nib = new Path();
        nib.moveTo(0, 0);
        nib.lineTo(-6, -24);
        nib.lineTo(7, -24);
        nib.close();
        canvas.drawPath(nib, paint);
        canvas.restore();
        paint.setColor(color);
    }

    private static float progress(float t, float start, float length) {
        return Math.max(0, Math.min(1, (t - start) / length));
    }

    /** The chaos meter, 1080x640: the needle flies up to the level and trembles when it is high. */
    static void gauge(Canvas canvas, Paint paint, int level, boolean swearing, float t) {
        float cx = 540, cy = 450, r = 390;
        RectF arc = new RectF(cx - r, cy - r, cx + r, cy + r);
        int[] colors = {0xff4c8c4a, 0xff6a994e, 0xff8aa84f, 0xffc9b035, 0xffe0a526, 0xffe5891f, 0xffe06a1c, 0xffd6451b, 0xffc1121f, 0xff8d0b17};
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(70);
        for (int i = 0; i < 10; i++) {
            paint.setColor(colors[i]);
            canvas.drawArc(arc, 180 + 18 * i + 1, 16, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff231b14);
        paint.setTypeface(AndroidUtilities.getTypeface("fonts/wthih_mono.ttf"));
        paint.setTextSize(38);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 1; i <= 10; i++) {
            double a = Math.toRadians(180 + 18 * i - 9);
            canvas.drawText(String.valueOf(i), cx + (r - 90) * (float) Math.cos(a), cy + (r - 90) * (float) Math.sin(a) + 13, paint);
        }
        // Ease out with a bounce past the target, then trembling.
        float p = progress(t, 0.2f, 1.2f);
        float q = p - 1;
        float eased = 1 + 2.4f * q * q * q + 1.4f * q * q;
        float shake = level >= 7 && p >= 1 ? (level - 6) * 0.55f * (float) Math.sin(t * 31) * (0.6f + 0.4f * (float) Math.sin(t * 7)) : 0;
        float angle = 180 + (18 * level - 9) * eased + shake;
        canvas.save();
        canvas.rotate(angle, cx, cy);
        Path needle = new Path();
        needle.moveTo(cx + r - 40, cy);
        needle.lineTo(cx - 40, cy - 18);
        needle.lineTo(cx - 40, cy + 18);
        needle.close();
        paint.setColor(0xff231b14);
        canvas.drawPath(needle, paint);
        canvas.restore();
        canvas.drawCircle(cx, cy, 44, paint);
        paint.setColor(0xffe0b65a);
        canvas.drawCircle(cx, cy, 18, paint);
        String word = level <= 3 ? "тишь да гладь" : level <= 6 ? "суета" : level <= 8 ? "бардак" : swearing ? "полный пиздец" : "полный хаос";
        paint.setColor(0xffc1121f);
        paint.setTypeface(AndroidUtilities.getTypeface("fonts/wthih_stamp.ttf"));
        paint.setTextSize(70);
        canvas.drawText(word + " · " + level + "/10", cx, 590, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    /**
     * Intro: the noise of a chat flies around in the dark, a red thread pulls it into one knot,
     * the knot bursts, the quill writes the title and a stamp opens the case.
     */
    static final class Intro {
        static final float STAMP_AT = 5.3f;
        static final float DURATION = 7f;
        private static final float BURST = 3.0f;
        private static final String[] NOISE = {
                "где?", "завтра?", "ахахах", "кто это начал", "я опоздаю", "+", "ок", "го", "??", "ну чё",
                "перезвони", "а деньги?", "я занят", "норм", "скинь фото", "во сколько?", "не могу", "лол",
                "ты где", "давай потом", "эй!", "серьёзно?", "жду", "всё отменяется"
        };

        private final float height;
        private final float cy;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface marck = AndroidUtilities.getTypeface("fonts/wthih_marck.ttf");
        private final Typeface distressed = AndroidUtilities.getTypeface("fonts/wthih_stamp.ttf");
        private final Writing title;
        private final float[][] bubbles = new float[NOISE.length][5];
        private final Path spiral = new Path();

        /** The scene is 1080 wide; height follows the screen. */
        Intro(float height) {
            this.height = height;
            cy = height * 0.45f;
            Typeface gothic = AndroidUtilities.getTypeface("fonts/wthih_gothic.ttf");
            title = new Writing(gothic, 190, 540, new float[]{cy - 70, cy + 130}, "What the hell", "is here?");
            Random random = new Random(11);
            for (int i = 0; i < bubbles.length; i++) {
                bubbles[i][0] = (float) (i * 2.39996);              // angle
                bubbles[i][1] = 190 + 520 * (i + 0.5f) / bubbles.length; // distance from the knot
                bubbles[i][2] = 0.25f + random.nextFloat() * 0.5f;  // turning speed
                bubbles[i][3] = random.nextFloat() * 0.6f;          // appearance
                bubbles[i][4] = random.nextFloat() * 20 - 10;       // tilt
            }
            // The thread comes from the edge and winds into a ball.
            spiral.moveTo(-60, cy - 620);
            spiral.quadTo(1000, cy - 560, 540 + 400, cy);
            for (int i = 1; i <= 260; i++) {
                double a = i * 0.19;
                float r = 400 - 340 * i / 260f + 26 * (float) Math.sin(i * 0.7);
                spiral.lineTo(540 + r * (float) Math.cos(a), cy + r * (float) Math.sin(a) * (0.75f + 0.25f * (float) Math.cos(i * 0.05)));
            }
        }

        void draw(Canvas canvas, float t) {
            canvas.drawColor(0xff0d0a09);

            if (t < BURST) {
                float pull = progress(t, 1.5f, BURST - 1.5f);
                pull = pull * pull;
                paint.setTypeface(marck);
                paint.setTextSize(52);
                for (int i = 0; i < bubbles.length; i++) {
                    float[] b = bubbles[i];
                    float appear = progress(t, b[3], 0.25f);
                    if (appear <= 0) {
                        continue;
                    }
                    double a = b[0] + t * b[2] + pull * 4;
                    float r = b[1] * (1 - 0.94f * pull);
                    float x = 540 + r * (float) Math.cos(a) * 0.85f, y = cy + r * (float) Math.sin(a) * 1.25f;
                    float half = paint.measureText(NOISE[i]) / 2 + 26;
                    float scale = appear * (1 - 0.7f * pull);
                    canvas.save();
                    canvas.scale(scale, scale, x, y);
                    canvas.rotate(b[4], x, y);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(i % 4 == 0 ? 0xff3a2a22 : 0xff24202a);
                    canvas.drawRoundRect(new RectF(x - half, y - 46, x + half, y + 34), 30, 30, paint);
                    paint.setColor(0xffe9e2d8);
                    canvas.drawText(NOISE[i], x - half + 26, y + 12, paint);
                    canvas.restore();
                }
                float thread = progress(t, 1.3f, BURST - 1.3f);
                if (thread > 0) {
                    PathMeasure measure = new PathMeasure(spiral, false);
                    Path part = new Path();
                    measure.getSegment(0, measure.getLength() * thread, part, true);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(7);
                    paint.setColor(RED);
                    canvas.drawPath(part, paint);
                }
                return;
            }

            // The knot bursts into sparks of red thread.
            float burst = progress(t, BURST, 0.7f);
            if (burst < 1) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * (1 - burst));
                paint.setColor(RED);
                for (int i = 0; i < 40; i++) {
                    double a = i * 2.39996;
                    float far = (60 + burst * (500 + (i % 7) * 70)), near = far - 90 * (1 - burst);
                    canvas.drawLine(540 + near * (float) Math.cos(a), cy + near * (float) Math.sin(a),
                            540 + far * (float) Math.cos(a), cy + far * (float) Math.sin(a), paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xffffffff);
                paint.setAlpha((int) (150 * (1 - progress(t, BURST, 0.25f))));
                canvas.drawRect(0, 0, 1080, height, paint);
                paint.setAlpha(255);
            }

            canvas.save();
            float since = t - STAMP_AT - 0.16f;
            if (since > 0 && since < 0.35f) {
                float shake = 14 * (1 - since / 0.35f);
                canvas.translate(shake * (float) Math.sin(since * 90), shake * (float) Math.cos(since * 70));
            }

            title.draw(canvas, progress(t, BURST + 0.2f, 2.2f) * 1.25f, 0xfff3ead9);

            // What is left of the thread underlines the title.
            float line = progress(t, BURST + 0.3f, 2f);
            if (line > 0) {
                Path wave = new Path();
                wave.moveTo(130, cy + 215);
                wave.quadTo(330, cy + 280, 540, cy + 225);
                wave.quadTo(750, cy + 170, 950, cy + 215);
                PathMeasure measure = new PathMeasure(wave, false);
                Path part = new Path();
                measure.getSegment(0, measure.getLength() * line, part, true);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8);
                paint.setColor(RED);
                canvas.drawPath(part, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(130, cy + 215, 14, paint);
                if (line >= 1) {
                    canvas.drawCircle(950, cy + 215, 14, paint);
                }
            }

            float stamp = progress(t, STAMP_AT, 0.18f);
            if (stamp > 0) {
                float x = 540, y = cy + 430;
                float scale = 1 + 2.2f * (1 - stamp) * (1 - stamp);
                canvas.save();
                canvas.scale(scale, scale, x, y);
                canvas.rotate(-8, x, y);
                paint.setTypeface(distressed);
                paint.setTextSize(78);
                float half = paint.measureText("ДЕЛО ОТКРЫТО") / 2 + 36;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10);
                paint.setColor(RED);
                canvas.drawRoundRect(new RectF(x - half, y - 74, x + half, y + 54), 16, 16, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawText("ДЕЛО ОТКРЫТО", x - half + 36, y + 18, paint);
                canvas.restore();
            }
            canvas.restore();
        }
    }
}
