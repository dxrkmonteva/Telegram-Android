package org.telegram.ui.Wthih;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;

/** Android views around the winter drawings. */
final class WthihWinterViews {

    private WthihWinterViews() {
    }

    /**
     * Frost over a freshly analysed case. A finger wipes it; wiped places slowly freeze again until
     * about half is clear, then all of it melts. Left alone for a while, it melts by itself.
     */
    static final class Frost extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint erase = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint refreeze = new Paint();
        private final Paint stamp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final boolean[][] wiped = new boolean[8][14];
        private final Rect from = new Rect();
        private final RectF to = new RectF();
        private Bitmap ice, mask, brush;
        private Canvas maskCanvas;
        private int cells;
        private long touched, refrozen, ticked;
        private boolean melting;
        private float lastX, lastY;

        private static final int DOWNSCALE = 4;

        Frost(Context context) {
            super(context);
            erase.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            refreeze.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            refreeze.setColor(0x0a000000);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            if (w <= 0 || h <= 0) {
                return;
            }
            // Full resolution, so that the ice stays crisp.
            ice = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            mask = Bitmap.createBitmap(Math.max(1, w / DOWNSCALE), Math.max(1, h / DOWNSCALE), Bitmap.Config.ARGB_8888);
            maskCanvas = new Canvas(mask);
            float middle = Math.min(h, AndroidUtilities.displaySize.y) * 0.45f;
            Canvas canvas = new Canvas(ice);
            canvas.drawColor(0xd8d3e6f5);
            Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
            shade.setShader(new RadialGradient(w / 2f, middle, Math.max(w, middle) * 1.1f,
                    new int[]{0x00ffffff, 0x30ffffff, 0xe0f4faff}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, shade);
            WthihWinter.crystals(canvas, paint, w, h);
            plaque(canvas, w, middle);
            brush = brush(AndroidUtilities.dp(40) / DOWNSCALE);
        }

        /** The words lie on a paper tag, so that nothing under the ice gets mixed with them. */
        private void plaque(Canvas canvas, int w, float middle) {
            Paint tag = new Paint(Paint.ANTI_ALIAS_FLAG);
            float half = Math.min(w * 0.42f, AndroidUtilities.dp(160));
            float height = AndroidUtilities.dp(58);
            canvas.save();
            canvas.rotate(-2, w / 2f, middle);
            tag.setColor(0xfffbf5e6);
            tag.setShadowLayer(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(3), 0x66223344);
            canvas.drawRoundRect(new RectF(w / 2f - half, middle - height, w / 2f + half, middle + height),
                    AndroidUtilities.dp(8), AndroidUtilities.dp(8), tag);
            tag.clearShadowLayer();
            tag.setColor(WthihPaper.RED);
            canvas.drawCircle(w / 2f, middle - height + AndroidUtilities.dp(13), AndroidUtilities.dp(6), tag);
            tag.setTextAlign(Paint.Align.CENTER);
            tag.setColor(0xff1d3a57);
            tag.setTypeface(WthihPaper.stamp());
            tag.setTextSize(half / 5.6f);
            canvas.drawText("Дело замёрзло", w / 2f, middle + AndroidUtilities.dp(6), tag);
            tag.setColor(WthihPaper.SOFT);
            tag.setTypeface(WthihPaper.marck());
            tag.setTextSize(half / 8.5f);
            canvas.drawText("протри пальцем", w / 2f, middle + AndroidUtilities.dp(36), tag);
            canvas.restore();
        }

        /** A round spot with a soft edge: what one touch of the finger clears. */
        private static Bitmap brush(int radius) {
            Bitmap bitmap = Bitmap.createBitmap(radius * 2, radius * 2, Bitmap.Config.ARGB_8888);
            Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
            soft.setShader(new RadialGradient(radius, radius, radius,
                    new int[]{0xff000000, 0xc0000000, 0}, new float[]{0.35f, 0.65f, 1}, Shader.TileMode.CLAMP));
            new Canvas(bitmap).drawCircle(radius, radius, radius, soft);
            return bitmap;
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
            from.set(0, 0, mask.getWidth(), mask.getHeight());
            to.set(0, 0, getWidth(), getHeight());
            int saved = canvas.saveLayer(to, null);
            canvas.drawBitmap(ice, 0, 0, paint);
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
            long now = SystemClock.uptimeMillis();
            touched = now;
            if (now - ticked > 70 && event.getActionMasked() != MotionEvent.ACTION_UP) {
                ticked = now;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            float radius = brush.getWidth() / 2f;
            float dx = (x - lastX) / DOWNSCALE, dy = (y - lastY) / DOWNSCALE;
            int steps = (int) (Math.hypot(dx, dy) / (radius / 4)) + 1;
            for (int i = 1; i <= steps; i++) {
                maskCanvas.drawBitmap(brush, lastX / DOWNSCALE + dx * i / steps - radius,
                        lastY / DOWNSCALE + dy * i / steps - radius, stamp);
            }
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
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            animate().alpha(0).setDuration(700).withEndAction(() -> setVisibility(GONE)).start();
        }
    }
}
