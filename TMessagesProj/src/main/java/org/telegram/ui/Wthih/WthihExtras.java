package org.telegram.ui.Wthih;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.LayoutHelper;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** The smaller windows: own calendar, personal files, predictions and the joke lie detector. */
final class WthihExtras {

    private static final int DOSSIER_MESSAGES = 1000;
    private static final String[] MONTHS = {"Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"};

    interface OnDates {
        /** Both days at midnight, from not after to. */
        void pick(Calendar from, Calendar to);
    }

    private final WthihController controller;
    private final WthihController.Chat chat;

    WthihExtras(WthihController controller, WthihController.Chat chat) {
        this.controller = controller;
        this.chat = chat;
    }

    private BottomSheet sheet(LinearLayout layout) {
        return WthihPaper.sheet(chat.context(), chat.resources(), layout);
    }

    private static void title(LinearLayout layout, String value) {
        WthihPaper.text(layout, value, 24, WthihPaper.INK, WthihPaper.stamp()).setGravity(Gravity.CENTER);
    }

    // Calendar.

    private static Calendar midnight(Calendar source) {
        Calendar c = (Calendar) source.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    void calendar(Runnable back, OnDates picked) {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        title(layout, "Выбрать даты");
        TextView hint = WthihPaper.text(layout, "", 20, WthihPaper.SOFT, WthihPaper.hand());
        hint.setGravity(Gravity.CENTER);
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        TextView go = WthihPaper.button(layout, "Разобрать", WthihPaper.RED, () -> { });

        final Calendar today = midnight(Calendar.getInstance());
        final Calendar month = (Calendar) today.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        final Calendar[] range = new Calendar[2];
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            hint.setText(range[0] == null ? "С какого дня?" : range[1] == null
                    ? "С " + day(range[0]) + ". Ткни последний день или жми «Разобрать»"
                    : "С " + day(range[0]) + " по " + day(range[1]));
            go.setAlpha(range[0] == null ? 0.4f : 1f);
            page.removeAllViews();

            LinearLayout header = new LinearLayout(context);
            page.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
            TextView previous = cell(context, "‹", 26, WthihPaper.INK);
            previous.setOnClickListener(v -> {
                month.add(Calendar.MONTH, -1);
                render[0].run();
            });
            header.addView(previous, LayoutHelper.createLinear(56, LayoutHelper.MATCH_PARENT));
            TextView name = cell(context, MONTHS[month.get(Calendar.MONTH)] + " " + month.get(Calendar.YEAR), 18, WthihPaper.INK);
            name.setTypeface(WthihPaper.stamp());
            header.addView(name, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
            boolean latest = month.get(Calendar.YEAR) == today.get(Calendar.YEAR) && month.get(Calendar.MONTH) == today.get(Calendar.MONTH);
            TextView next = cell(context, "›", 26, latest ? 0x40231b14 : WthihPaper.INK);
            next.setOnClickListener(v -> {
                if (!latest) {
                    month.add(Calendar.MONTH, 1);
                    render[0].run();
                }
            });
            header.addView(next, LayoutHelper.createLinear(56, LayoutHelper.MATCH_PARENT));

            String[] week = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
            LinearLayout row = week(context, page, 26);
            for (int i = 0; i < 7; i++) {
                TextView label = cell(context, week[i], 13, i > 4 ? WthihPaper.RED : WthihPaper.SOFT);
                label.setTypeface(WthihPaper.mono());
                row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
            }
            int skip = (month.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            int days = month.getActualMaximum(Calendar.DAY_OF_MONTH);
            for (int i = 0; i < (skip + days + 6) / 7 * 7; i++) {
                if (i % 7 == 0) {
                    row = week(context, page, 40);
                }
                int number = i - skip + 1;
                if (number < 1 || number > days) {
                    row.addView(new View(context), LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
                    continue;
                }
                final Calendar date = (Calendar) month.clone();
                date.set(Calendar.DAY_OF_MONTH, number);
                boolean future = date.after(today);
                boolean edge = date.equals(range[0]) || date.equals(range[1]);
                boolean inside = range[1] != null && date.after(range[0]) && date.before(range[1]);
                TextView view = cell(context, String.valueOf(number), 16,
                        future ? 0x40231b14 : edge ? WthihPaper.PAPER : date.equals(today) ? WthihPaper.RED : WthihPaper.INK);
                view.setTypeface(WthihPaper.mono());
                if (edge) {
                    view.setBackground(WthihPaper.round(WthihPaper.RED, 20));
                } else if (inside) {
                    view.setBackground(WthihPaper.round(0x33c1121f, 4));
                }
                view.setOnClickListener(v -> {
                    if (future) {
                        return;
                    }
                    if (range[0] == null || range[1] != null) {
                        range[0] = date;
                        range[1] = null;
                    } else if (date.before(range[0])) {
                        range[1] = range[0];
                        range[0] = date;
                    } else {
                        range[1] = date;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    render[0].run();
                });
                row.addView(view, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 0, 1, 2, 1, 2));
            }
        };
        go.setOnClickListener(v -> WthihPaper.once(() -> {
            if (range[0] == null || leaving[0]) {
                return;
            }
            leaving[0] = true;
            target.dismiss();
            picked.pick(range[0], range[1] == null ? range[0] : range[1]);
        }));
        render[0].run();
        target.show();
    }

    private static String day(Calendar c) {
        return android.text.format.DateFormat.format("dd.MM.yyyy", c).toString();
    }

    private static LinearLayout week(Context context, LinearLayout page, int height) {
        LinearLayout row = new LinearLayout(context);
        row.setPadding(AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6), 0);
        page.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, height));
        return row;
    }

    private static TextView cell(Context context, String value, int size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    // Personal files.

    void dossier(Runnable back) {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        AtomicBoolean cancelled = new AtomicBoolean();
        final boolean[] leaving = new boolean[1];
        target.setOnDismissListener((android.content.DialogInterface.OnDismissListener) d -> {
            cancelled.set(true);
            if (!leaving[0]) {
                controller.goBack(back);
            }
        });
        title(layout, "Досье");
        WthihPaper.text(layout, "Поднимаю архивы…", 22, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
        target.show();
        WthihEngine.history(chat.account(), chat.dialogId(), chat.topicId(), DOSSIER_MESSAGES, cancelled, messages -> {
            try {
                if (messages == null || messages.isEmpty()) {
                    layout.removeAllViews();
                    title(layout, "Досье");
                    WthihPaper.text(layout, messages == null ? "Не получилось прочитать переписку." : "Здесь пока не на кого заводить дело.",
                            20, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
                    return;
                }
                List<JSONObject> people = WthihCore.dossiers(messages);
                List<JSONObject> hall = WthihCore.hall(WthihStore.reports(controller.chatKey()));
                leaving[0] = true;
                target.dismiss();
                showPeople(people, hall, messages.size(), back);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private void showPeople(List<JSONObject> people, List<JSONObject> hall, int total, Runnable back) {
        LinearLayout layout = WthihPaper.column(chat.context());
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        title(layout, "На кого дело?");
        WthihPaper.text(layout, "По последним " + total + " сообщениям", 13, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
        for (int i = 0; i < people.size() && i < 40; i++) {
            JSONObject person = people.get(i);
            TextView row = WthihPaper.text(layout, "📁  " + person.optString("name") + " · " + person.optInt("count"), 20,
                    WthihPaper.INK, WthihPaper.marck());
            row.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
            ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
            WthihPaper.clickable(row, WthihPaper.PAPER, 8, () -> {
                leaving[0] = true;
                target.dismiss();
                showPerson(person, hall, () -> showPeople(people, hall, total, back));
            });
        }
        target.show();
    }

    private void showPerson(JSONObject person, List<JSONObject> hall, Runnable back) {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        controller.returnTo(target, back);
        title(layout, "Личное дело");
        WthihPaper.text(layout, person.optString("name"), 28, WthihPaper.RED, WthihPaper.marck()).setGravity(Gravity.CENTER);

        LinearLayout numbers = WthihPaper.page(layout, WthihPaper.PAPER);
        WthihPaper.text(numbers, "Сообщений: " + person.optInt("count") + " (" + person.optInt("share") + "% всех)"
                + "\nСредняя длина: " + person.optInt("length") + " знаков"
                + "\nВопросов: " + person.optInt("questions")
                + "\nГолосовых: " + person.optInt("voices"), 15, WthihPaper.INK, WthihPaper.mono());

        LinearLayout hours = WthihPaper.page(layout, WthihPaper.PAPER);
        int peak = person.optInt("peak");
        WthihPaper.text(hours, "Выходит на связь: чаще всего в " + peak + ":00–" + (peak + 1) % 24 + ":00", 15,
                WthihPaper.RED, WthihPaper.stamp());
        hours.addView(chart(context, person.optJSONArray("hours"), peak), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 96));

        JSONArray words = person.optJSONArray("words");
        if (words != null && words.length() > 0) {
            LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
            WthihPaper.text(page, "Любимые слова", 15, WthihPaper.RED, WthihPaper.stamp());
            for (int i = 0; i < words.length(); i++) {
                WthihPaper.text(page, words.optString(i), 21, WthihPaper.INK, WthihPaper.hand());
            }
        }

        LinearLayout page = WthihPaper.page(layout, WthihPaper.BADGE);
        WthihPaper.text(page, "Судимости", 15, WthihPaper.GOLD, WthihPaper.stamp());
        String titles = null;
        for (JSONObject awarded : hall) {
            if (awarded.optString("name").equals(person.optString("name"))) {
                titles = awarded.optString("titles");
                break;
            }
        }
        WthihPaper.text(page, titles == null ? "Пока чист. Номинации появляются после разборов." : titles,
                19, WthihPaper.PAPER, WthihPaper.hand());
        target.show();
    }

    private static View chart(Context context, JSONArray hours, int peak) {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        return new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                int most = 1;
                for (int h = 0; hours != null && h < 24; h++) {
                    most = Math.max(most, hours.optInt(h));
                }
                float left = AndroidUtilities.dp(18), step = (getWidth() - 2 * left) / 24f;
                float base = getHeight() - AndroidUtilities.dp(18);
                paint.setTextSize(AndroidUtilities.dp(11));
                paint.setTextAlign(Paint.Align.CENTER);
                for (int h = 0; h < 24; h++) {
                    float x = left + h * step;
                    float height = (base - AndroidUtilities.dp(8)) * (hours == null ? 0 : hours.optInt(h)) / most;
                    paint.setColor(h == peak ? WthihPaper.RED : 0x806e5a44);
                    canvas.drawRect(x + step * 0.15f, base - Math.max(height, 2), x + step * 0.85f, base, paint);
                    if (h % 6 == 0) {
                        paint.setColor(WthihPaper.SOFT);
                        canvas.drawText(h + ":00", x + step / 2, base + AndroidUtilities.dp(13), paint);
                    }
                }
            }
        };
    }

    // Predictions.

    void predictions(Runnable back) {
        Calendar now = Calendar.getInstance();
        int year = now.get(Calendar.YEAR) + (now.get(Calendar.MONTH) >= Calendar.NOVEMBER ? 1 : 0);
        JSONObject saved = WthihStore.block(predictionKey(year));
        if (saved != null) {
            LinearLayout layout = WthihPaper.column(chat.context());
            BottomSheet target = sheet(layout);
            showPredictions(layout, target, controller.returnTo(target, back), saved, year, back);
            target.show();
        } else {
            askPredictions(year, back);
        }
    }

    private String predictionKey(int year) {
        return "predictions_" + controller.chatKey() + "_" + year;
    }

    private void askPredictions(int year, Runnable back) {
        if (WthihStore.apiKey().isEmpty()) {
            controller.showSettings(() -> askPredictions(year, back));
            return;
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        final String key = predictionKey(year);
        WthihEngine.Job job = WthihEngine.predictions(chat.account(), chat.dialogId(), chat.topicId(), year, new WthihEngine.Verdict() {
            @Override
            public void onVerdict(JSONObject predictions) {
                controller.busy(false);
                WthihStore.saveBlock(key, predictions);
                if (target.isShowing()) {
                    showPredictions(layout, target, leaving, predictions, year, back);
                } else if (!controller.destroyed()) {
                    Toast.makeText(context, "Предсказания готовы: открой их ещё раз, это бесплатно", Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onError(String message) {
                controller.busy(false);
                layout.removeAllViews();
                WthihPaper.text(layout, "Не получилось", 22, WthihPaper.RED, WthihPaper.stamp());
                WthihPaper.text(layout, message, 15, WthihPaper.INK, null);
            }
        });
        if (job == null) {
            Toast.makeText(context, "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
            return;
        }
        controller.busy(true);
        waiting(layout, target, job, "Раскладываю карты…");
        target.show();
    }

    private void waiting(LinearLayout layout, BottomSheet target, WthihEngine.Job job, String text) {
        WthihPaper.text(layout, text, 22, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
        if (WthihStore.animations()) {
            layout.addView(WthihAnim.quill(chat.context(), WthihPaper.INK), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 92));
        }
        WthihPaper.link(layout, "Отменить", () -> {
            job.cancel();
            controller.busy(false);
            target.dismiss();
        });
    }

    private void showPredictions(LinearLayout layout, BottomSheet target, boolean[] leaving, JSONObject predictions, int year, Runnable back) {
        layout.removeAllViews();
        title(layout, "Предсказания на " + year);
        JSONArray people = predictions.optJSONArray("people");
        for (int i = 0; people != null && i < people.length(); i++) {
            JSONObject person = people.optJSONObject(i);
            LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
            WthihPaper.text(page, person.optString("name"), 21, WthihPaper.RED, WthihPaper.marck());
            WthihPaper.text(page, person.optString("prediction"), 20, WthihPaper.INK, WthihPaper.hand());
        }
        WthihPaper.button(layout, "Отправить картинкой", WthihPaper.RED, () -> {
            Bitmap bitmap = WthihCard.predictions(predictions, year);
            leaving[0] = true;
            target.dismiss();
            controller.preview(bitmap, "🔮 Предсказания на " + year, () -> predictions(back));
        });
        WthihPaper.button(layout, "Отправить текстом", WthihPaper.BADGE, () -> {
            leaving[0] = true;
            target.dismiss();
            chat.share(WthihCore.predictionText(predictions, year));
        });
        WthihPaper.link(layout, "Спросить заново (1 запрос)", () -> {
            leaving[0] = true;
            target.dismiss();
            askPredictions(year, back);
        });
    }

    // The lie detector.

    void lie(int messageId) {
        if (WthihStore.apiKey().isEmpty()) {
            controller.showSettings(() -> lie(messageId));
            return;
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        final boolean swearing = WthihStore.swearing();
        final Detector detector = new Detector(context);
        final TextView[] status = new TextView[1];
        final View[] cancel = new View[1];
        WthihEngine.Job job = WthihEngine.lie(chat.account(), chat.dialogId(), chat.topicId(), messageId, new WthihEngine.Verdict() {
            @Override
            public void onVerdict(JSONObject result) {
                controller.busy(false);
                if (!target.isShowing()) {
                    if (!controller.destroyed()) {
                        Toast.makeText(context, "Детектор закончил: проверь это сообщение ещё раз, это бесплатно", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                layout.removeView(cancel[0]);
                status[0].setText("Стрелка успокаивается…");
                detector.settle(result.optInt("level"), () -> showLie(layout, target, status[0], result, swearing));
            }

            @Override
            public void onError(String message) {
                controller.busy(false);
                layout.removeAllViews();
                WthihPaper.text(layout, "Не получилось", 22, WthihPaper.RED, WthihPaper.stamp());
                WthihPaper.text(layout, message, 15, WthihPaper.INK, null);
            }
        });
        if (job == null) {
            Toast.makeText(context, "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
            return;
        }
        controller.busy(true);
        title(layout, swearing ? "Детектор пиздежа" : "Детектор лжи");
        layout.addView(detector, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 190));
        status[0] = WthihPaper.text(layout, "Подключаю датчики…", 22, WthihPaper.INK, WthihPaper.hand());
        status[0].setGravity(Gravity.CENTER);
        cancel[0] = WthihPaper.link(layout, "Отменить", () -> {
            job.cancel();
            controller.busy(false);
            target.dismiss();
        });
        target.show();
    }

    private void showLie(LinearLayout layout, BottomSheet target, TextView status, JSONObject result, boolean swearing) {
        layout.removeView(status);
        int level = result.optInt("level");
        TextView word = WthihPaper.text(layout, WthihCore.lieWord(level, swearing), 30,
                level < 34 ? 0xff2e6b3a : level < 67 ? 0xff9a6a00 : WthihPaper.RED, WthihPaper.stamp());
        word.setGravity(Gravity.CENTER);
        word.setRotation(-4);
        word.setScaleX(2f);
        word.setScaleY(2f);
        word.setAlpha(0);
        word.animate().scaleX(1).scaleY(1).alpha(1).setDuration(220)
                .withEndAction(() -> word.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)).start();
        String quote = result.optString("quote");
        if (quote.length() > 200) {
            quote = quote.substring(0, 200) + "…";
        }
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        WthihPaper.text(page, result.optString("who"), 17, WthihPaper.RED, WthihPaper.marck());
        WthihPaper.text(page, "«" + quote + "»", 14, WthihPaper.SOFT, null);
        WthihPaper.text(page, result.optString("explanation"), 20, WthihPaper.INK, WthihPaper.hand());
        WthihPaper.text(layout, "Это шутка, а не экспертиза: детектор гадает по тексту.", 12, WthihPaper.SOFT, WthihPaper.mono())
                .setGravity(Gravity.CENTER);
        final String shared = (swearing ? "🚨 Детектор пиздежа: " : "🚨 Детектор лжи: ") + WthihCore.lieWord(level, swearing)
                + " (" + level + "/100)\n\n" + result.optString("who") + ": «" + quote + "»\n\n" + result.optString("explanation");
        WthihPaper.button(layout, "Отправить текстом", WthihPaper.RED, () -> {
            target.dismiss();
            chat.share(shared);
        });
    }

    /** A dial with a needle that jerks until the answer comes, then swings to it. */
    static final class Detector extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF arc = new android.graphics.RectF();
        private final boolean animated = WthihStore.animations();
        private int target = -1;
        private float level = 8, speed;
        private long last, settledAt, tick;
        private Runnable done;

        Detector(Context context) {
            super(context);
        }

        void settle(int value, Runnable then) {
            target = value;
            done = then;
            settledAt = SystemClock.uptimeMillis();
            if (!animated) {
                level = value;
                finish();
            }
            invalidate();
        }

        private void finish() {
            Runnable then = done;
            done = null;
            if (then != null) {
                post(then);
            }
        }

        private void move() {
            long now = SystemClock.uptimeMillis();
            float dt = last == 0 ? 0.016f : Math.min((now - last) / 1000f, 0.05f);
            last = now;
            float aim = target;
            if (target < 0) {
                // Nervous jumps while waiting.
                aim = 50 + 42 * (float) (Math.sin(now / 170.0) * Math.sin(now / 410.0 + 1) + 0.25 * Math.sin(now / 47.0));
                if (now - tick > 260) {
                    tick = now;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
            speed += (aim - level) * 90 * dt;
            speed *= (float) Math.exp(-(target < 0 ? 6 : 4.5f) * dt);
            level += speed * dt;
            if (target >= 0 && done != null && now - settledAt > 1600) {
                level = target;
                speed = 0;
                finish();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean moving = animated && (target < 0 || done != null);
            if (moving) {
                move();
            }
            float cx = getWidth() / 2f, cy = getHeight() - AndroidUtilities.dp(22);
            float r = Math.min(cy - AndroidUtilities.dp(14), getWidth() / 2f - AndroidUtilities.dp(30));
            arc.set(cx - r, cy - r, cx + r, cy + r);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(18));
            paint.setStrokeCap(Paint.Cap.BUTT);
            int[] zones = {0xff3f8a4d, 0xffd59a1c, WthihPaper.RED};
            for (int i = 0; i < 3; i++) {
                paint.setColor(zones[i]);
                canvas.drawArc(arc, 180 + i * 60 + 1, 58, false, paint);
            }
            paint.setStrokeWidth(AndroidUtilities.dp(2));
            paint.setColor(WthihPaper.INK);
            for (int i = 0; i <= 20; i++) {
                double a = Math.PI * (1 + i / 20.0);
                float inner = r - AndroidUtilities.dp(i % 5 == 0 ? 26 : 19);
                canvas.drawLine(cx + (float) Math.cos(a) * inner, cy + (float) Math.sin(a) * inner,
                        cx + (float) Math.cos(a) * (r - AndroidUtilities.dp(12)), cy + (float) Math.sin(a) * (r - AndroidUtilities.dp(12)), paint);
            }
            double angle = Math.PI * (1 + Math.max(0, Math.min(100, level)) / 100.0);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(AndroidUtilities.dp(4));
            paint.setColor(WthihPaper.INK);
            canvas.drawLine(cx, cy, cx + (float) Math.cos(angle) * (r - AndroidUtilities.dp(4)),
                    cy + (float) Math.sin(angle) * (r - AndroidUtilities.dp(4)), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, AndroidUtilities.dp(10), paint);
            paint.setColor(WthihPaper.GOLD);
            canvas.drawCircle(cx, cy, AndroidUtilities.dp(4), paint);
            if (moving) {
                postInvalidateOnAnimation();
            }
        }
    }
}
