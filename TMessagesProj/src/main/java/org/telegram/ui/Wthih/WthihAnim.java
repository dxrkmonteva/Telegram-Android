package org.telegram.ui.Wthih;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

/** Android views around the animations. A tap skips any full-screen one. */
final class WthihAnim {

    private WthihAnim() {
    }

    private interface Scene {
        void draw(Canvas canvas, int width, int height, float t);
    }

    private static final class SceneView extends View {
        private final Scene scene;
        private final float duration;
        private final float stampAt;
        private Runnable finished;
        private long started;
        private boolean stamped;

        SceneView(Context context, Scene scene, float duration, float stampAt) {
            super(context);
            this.scene = scene;
            this.duration = duration;
            this.stampAt = stampAt;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (started == 0) {
                started = SystemClock.uptimeMillis();
            }
            float t = (SystemClock.uptimeMillis() - started) / 1000f;
            scene.draw(canvas, getWidth(), getHeight(), t);
            if (!stamped && t >= stampAt) {
                stamped = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
            if (t < duration) {
                postInvalidateOnAnimation();
            } else if (finished != null) {
                Runnable run = finished;
                finished = null;
                post(run);
            }
        }
    }

    /** Shows a scene over the whole screen; then runs once when it ends, is tapped or is closed. */
    private static void fullScreen(Context context, SceneView view, int background, Runnable then) {
        try {
            Dialog dialog = new Dialog(context, android.R.style.Theme_Translucent_NoTitleBar);
            view.finished = () -> {
                try {
                    dialog.dismiss();
                } catch (Exception e) {
                    FileLog.e(e);
                }
            };
            view.setOnClickListener(v -> dialog.dismiss());
            dialog.setContentView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            dialog.setOnDismissListener(d -> {
                if (then != null) {
                    then.run();
                }
            });
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(background));
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
            dialog.show();
        } catch (Exception e) {
            FileLog.e(e);
            if (then != null) {
                then.run();
            }
        }
    }

    static void intro(Context context, Runnable then) {
        final WthihScenes.Intro[] intro = new WthihScenes.Intro[1];
        SceneView view = new SceneView(context, (canvas, width, height, t) -> {
            float scale = width / 1080f;
            if (intro[0] == null) {
                intro[0] = new WthihScenes.Intro(height / scale);
            }
            canvas.save();
            canvas.scale(scale, scale);
            intro[0].draw(canvas, t);
            canvas.restore();
        }, WthihScenes.Intro.DURATION, WthihScenes.Intro.STAMP_AT);
        fullScreen(context, view, 0xff0d0a09, then);
    }

    /** The evidence board assembling itself before the analysis is shown. */
    static void board(Context context, JSONObject report, int count) {
        WthihBoard board = new WthihBoard(report, count);
        SceneView view = new SceneView(context, (canvas, width, height, t) -> {
            float scale = Math.min(width / 1080f, height / 1440f);
            canvas.save();
            canvas.translate((width - 1080 * scale) / 2, (height - 1440 * scale) / 2);
            canvas.scale(scale, scale);
            board.draw(canvas, t);
            canvas.restore();
        }, board.duration(), board.stampTime());
        fullScreen(context, view, 0xf0140d07, null);
    }

    /** The quill writing the title over and over while the analysis runs. */
    static View quill(Context context, int color) {
        final Typeface gothic = AndroidUtilities.getTypeface("fonts/wthih_gothic.ttf");
        return new View(context) {
            private WthihScenes.Writing writing;
            private long started;

            @Override
            protected void onDraw(Canvas canvas) {
                if (writing == null) {
                    float size = Math.min(getHeight() * 0.42f, getWidth() / 10.5f);
                    writing = new WthihScenes.Writing(gothic, size, getWidth() / 2f, new float[]{getHeight() * 0.68f}, "What the hell is here?");
                    started = SystemClock.uptimeMillis();
                }
                float t = (SystemClock.uptimeMillis() - started) % 6500 / 1000f;
                writing.draw(canvas, t / 4f, color);
                postInvalidateOnAnimation();
            }

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                writing = null;
            }
        };
    }

    /** The chaos meter; it trembles for a few seconds and then rests. A tap replays it. */
    static View gauge(Context context, int level, boolean swearing) {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        View view = new View(context) {
            private long started;

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                setMeasuredDimension(width, width * 640 / 1080);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (started == 0) {
                    started = SystemClock.uptimeMillis();
                }
                float t = WthihStore.animations() ? (SystemClock.uptimeMillis() - started) / 1000f : 100;
                canvas.save();
                canvas.scale(getWidth() / 1080f, getWidth() / 1080f);
                WthihScenes.gauge(canvas, paint, level, swearing, Math.min(t, 6f));
                canvas.restore();
                if (t < 6) {
                    postInvalidateOnAnimation();
                }
            }

            @Override
            public boolean performClick() {
                started = 0;
                invalidate();
                return super.performClick();
            }
        };
        view.setOnClickListener(v -> {
        });
        return view;
    }

    /** Bars of the chaos level, oldest first. */
    static View history(Context context, int[] levels, int textColor) {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        return new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                float step = Math.min(AndroidUtilities.dp(34), (getWidth() - AndroidUtilities.dp(42)) / (float) levels.length);
                float base = getHeight() - AndroidUtilities.dp(4);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);
                paint.setTextSize(AndroidUtilities.dp(11));
                for (int i = 0; i < levels.length; i++) {
                    float left = AndroidUtilities.dp(21) + i * step;
                    float top = base - (getHeight() - AndroidUtilities.dp(22)) * levels[i] / 10f;
                    paint.setColor(i == levels.length - 1 ? 0xffc1121f : 0x80c1121f);
                    canvas.drawRoundRect(new android.graphics.RectF(left, top, left + step * 0.65f, base),
                            AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                    paint.setColor(textColor);
                    canvas.drawText(String.valueOf(levels[i]), left + step * 0.325f, top - AndroidUtilities.dp(4), paint);
                }
            }
        };
    }
}
