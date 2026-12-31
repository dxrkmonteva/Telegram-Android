package org.telegram.ui.Wthih;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Android views around the winter drawings. */
final class WthihWinterViews {

    private WthihWinterViews() {
    }

    /** Cases already thawed since the app started: ice comes once, not on every return to a case. */
    static final Set<String> thawed = new HashSet<>();

    /**
     * Frost over a whole case. A finger wipes it; wiped places slowly freeze again until more than half
     * is clear, then all of it melts. Left alone for a while, it melts by itself.
     */
    static final class Frost extends View {
        private final String key;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint erase = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint refreeze = new Paint();
        private final boolean[][] wiped = new boolean[8][14];
        private Bitmap ice, mask;
        private Canvas maskCanvas;
        private int cells;
        private long touched, refrozen;
        private boolean melting;
        private float lastX, lastY;

        private static final int DOWNSCALE = 3;

        Frost(Context context, String key) {
            super(context);
            this.key = key;
            erase.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            refreeze.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            refreeze.setColor(0x0a000000);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            if (w <= 0 || h <= 0) {
                return;
            }
            int iw = Math.max(1, w / DOWNSCALE), ih = Math.max(1, h / DOWNSCALE);
            ice = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
            mask = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
            maskCanvas = new Canvas(mask);
            Canvas canvas = new Canvas(ice);
            canvas.drawColor(0xf0cfe2f2);
            WthihWinter.crystals(canvas, paint, iw, ih);
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(0xff1d3a57);
            text.setTypeface(WthihPaper.stamp());
            text.setTextSize(iw / 11f);
            float middle = Math.min(ih / 2f, AndroidUtilities.displaySize.y / (2f * DOWNSCALE));
            canvas.drawText("Дело замёрзло", iw / 2f, middle, text);
            text.setTypeface(WthihPaper.marck());
            text.setTextSize(iw / 17f);
            canvas.drawText("протри пальцем", iw / 2f, middle + iw / 10f, text);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (ice == null) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            // Time behind another window (the evidence board) does not count.
            if (touched == 0 || !hasWindowFocus()) {
                touched = now;
            }
            if (!melting && now - refrozen > 250) {
                refrozen = now;
                maskCanvas.drawRect(0, 0, mask.getWidth(), mask.getHeight(), refreeze);
            }
            if (!melting && now - touched > 14000) {
                melt();
            }
            Rect from = new Rect(0, 0, ice.getWidth(), ice.getHeight());
            RectF to = new RectF(0, 0, getWidth(), getHeight());
            int saved = canvas.saveLayer(to, null);
            canvas.drawBitmap(ice, from, to, paint);
            canvas.drawBitmap(mask, from, to, erase);
            canvas.restoreToCount(saved);
            postInvalidateDelayed(50);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (mask == null || melting) {
                return false;
            }
            float x = event.getX(), y = event.getY();
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                lastX = x;
                lastY = y;
            }
            touched = SystemClock.uptimeMillis();
            float radius = AndroidUtilities.dp(34);
            Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
            brush.setStrokeCap(Paint.Cap.ROUND);
            brush.setStrokeWidth(radius * 2 / DOWNSCALE);
            brush.setColor(0xff000000);
            maskCanvas.drawCircle(x / DOWNSCALE, y / DOWNSCALE, radius / DOWNSCALE, brush);
            maskCanvas.drawLine(lastX / DOWNSCALE, lastY / DOWNSCALE, x / DOWNSCALE, y / DOWNSCALE, brush);
            count(lastX, lastY, x, y);
            lastX = x;
            lastY = y;
            // Only the part that is on screen has to be wiped.
            float visible = Math.min(1, AndroidUtilities.displaySize.y / (float) getHeight());
            if (cells > 8 * 14 * visible * 0.5f) {
                melt();
            }
            invalidate();
            return true;
        }

        private void count(float x1, float y1, float x2, float y2) {
            for (int i = 0; i <= 8; i++) {
                float x = x1 + (x2 - x1) * i / 8, y = y1 + (y2 - y1) * i / 8;
                int column = Math.max(0, Math.min(7, (int) (x * 8 / getWidth())));
                int row = Math.max(0, Math.min(13, (int) (y * 14 / getHeight())));
                if (!wiped[column][row]) {
                    wiped[column][row] = true;
                    cells++;
                }
            }
        }

        private void melt() {
            melting = true;
            thawed.add(key);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            animate().alpha(0).setDuration(700).withEndAction(() -> setVisibility(GONE)).start();
        }
    }

    private static final String[] LINES = {
            "Холодно. Как их отношения.", "Не трогай, я при исполнении.", "Опять ты? Дело само себя не раскроет.",
            "Следы ведут к самому болтливому.", "Мне не платят за переработки.", "Шарф — улика. Не спрашивай.",
    };
    private static final String[] LINES_SWEARING = {
            "Холодно, блядь. Как их отношения.", "Руки убрал, я при исполнении.", "Опять ты? Заебал, но ладно.",
            "Следы ведут к самому пиздливому.", "Мне за эту хуйню не доплачивают.", "Яйца отморожу, пока они договорятся.",
    };

    /** The detective walking along the top edge of the folder; a tap makes him grumble. */
    static View detective(Context context) {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long started = SystemClock.uptimeMillis();
        final float[] spoke = {-100};
        final int[] line = {(int) (started % LINES.length)};
        View view = new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                float t = (SystemClock.uptimeMillis() - started) / 1000f;
                float dp = AndroidUtilities.dp(1);
                float ground = getHeight() - 8 * dp;
                float left = 30 * dp, right = getWidth() - 60 * dp;
                // Walk, look around, walk, warm the hands: one round per side.
                float[] stages = {5f, 2.2f, 2.8f};
                float round = 2 * (stages[0] + stages[1] + stages[2]);
                float at = t % round;
                int dir = at < round / 2 ? 1 : -1;
                at %= round / 2;
                int pose;
                float walked;
                if (at < stages[0] / 2) {
                    pose = WthihWinter.WALK;
                    walked = at / stages[0];
                } else if (at < stages[0] / 2 + stages[1]) {
                    pose = WthihWinter.LOOK;
                    walked = 0.5f;
                } else if (at < stages[0] + stages[1]) {
                    pose = WthihWinter.WALK;
                    walked = (at - stages[1]) / stages[0];
                } else {
                    pose = WthihWinter.WARM;
                    walked = 1;
                }
                float x = dir > 0 ? left + (right - left) * walked : right - (right - left) * walked;

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xfff7fbff);
                canvas.drawRoundRect(new RectF(8 * dp, ground, getWidth() - 8 * dp, ground + 7 * dp), 4 * dp, 4 * dp, paint);
                for (float f = x - dir * 22 * dp; f > left && f < right; f -= dir * 14 * dp) {
                    float age = Math.abs(x - f) / (130 * dp);
                    if (age < 1) {
                        WthihWinter.footprint(canvas, paint, f, ground + 3 * dp, dp * 0.6f, (int) (200 * (1 - age)));
                    }
                }
                WthihWinter.detective(canvas, paint, x, ground + dp, dp * 0.66f, dir, pose, t);

                if (t - spoke[0] < 3) {
                    String text = (WthihStore.swearing() ? LINES_SWEARING : LINES)[line[0] % LINES.length];
                    paint.setTypeface(WthihPaper.marck());
                    paint.setTextSize(13 * dp);
                    float width = paint.measureText(text) + 16 * dp;
                    float start = x + 26 * dp + width < getWidth() ? x + 26 * dp : x - 26 * dp - width;
                    start = Math.max(4 * dp, start);
                    paint.setColor(0xfffbf5e6);
                    canvas.drawRoundRect(new RectF(start, 6 * dp, start + width, 28 * dp), 10 * dp, 10 * dp, paint);
                    paint.setColor(WthihPaper.INK);
                    canvas.drawText(text, start + 8 * dp, 22 * dp, paint);
                }
                postInvalidateDelayed(33);
            }
        };
        view.setOnClickListener(v -> {
            spoke[0] = (SystemClock.uptimeMillis() - started) / 1000f;
            line[0]++;
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            v.invalidate();
        });
        view.setContentDescription("Сыщик");
        return view;
    }

    private static final Pattern PROGRESS = Pattern.compile("запрос (\\d+) из (\\d+)");

    /** The footprints shown while the analysis runs; each part of the chat is one more drift to search. */
    static final class Trail extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long started = SystemClock.uptimeMillis();
        private int step = 1, steps = 1;
        private float walked;
        private long drawn;

        Trail(Context context) {
            super(context);
        }

        /** Takes the step number out of a status like "запрос 2 из 5". */
        void status(String value) {
            Matcher matcher = value == null ? null : PROGRESS.matcher(value);
            if (matcher != null && matcher.find()) {
                step = Math.max(1, Integer.parseInt(matcher.group(1)));
                steps = Math.max(step, Integer.parseInt(matcher.group(2)));
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            setMeasuredDimension(width, width * 300 / 1080);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            float passed = drawn == 0 ? 0 : Math.min(0.1f, (now - drawn) / 1000f);
            drawn = now;
            // Many parts share at most six drifts.
            int drifts = Math.min(6, steps);
            int current = (step - 1) * drifts / steps;
            float target = (current + 0.82f) / drifts;
            walked = Math.min(target, walked + passed * 0.22f);
            float t = (now - started) / 1000f;
            canvas.save();
            canvas.scale(getWidth() / 1080f, getWidth() / 1080f);
            WthihWinter.trail(canvas, paint, walked, current, drifts, walked >= target, t);
            canvas.restore();
            postInvalidateDelayed(33);
        }
    }
}
