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
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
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
        calendar(back, "Разобрать", picked);
    }

    void calendar(Runnable back, String action, OnDates picked) {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        title(layout, "Выбрать даты");
        TextView hint = WthihPaper.text(layout, "", 20, WthihPaper.SOFT, WthihPaper.hand());
        hint.setGravity(Gravity.CENTER);
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        TextView go = WthihPaper.button(layout, action, WthihPaper.RED, () -> { });

        final Calendar today = midnight(Calendar.getInstance());
        final Calendar month = (Calendar) today.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        final Calendar[] range = new Calendar[2];
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            hint.setText(range[0] == null ? "С какого дня?" : range[1] == null
                    ? "С " + day(range[0]) + ". Ткни последний день или жми «" + action + "»"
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

    private interface OnHistory {
        void show(List<WthihCore.Msg> messages) throws Exception;
    }

    private void withHistory(String heading, Runnable back, OnHistory next) {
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
        title(layout, heading);
        WthihPaper.text(layout, "Поднимаю архивы…", 22, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
        target.show();
        WthihEngine.history(chat.account(), chat.dialogId(), chat.topicId(), DOSSIER_MESSAGES, cancelled, messages -> {
            try {
                if (messages == null || messages.isEmpty()) {
                    layout.removeAllViews();
                    title(layout, heading);
                    WthihPaper.text(layout, messages == null ? "Не получилось прочитать переписку." : "Здесь пока не на кого заводить дело.",
                            20, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
                    return;
                }
                leaving[0] = true;
                target.dismiss();
                next.show(messages);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    void dossier(Runnable back) {
        withHistory("Досье", back, messages -> showPeople(WthihCore.dossiers(messages),
                WthihCore.hall(WthihStore.reports(controller.chatKey())), messages.size(), back));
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

    // A case on two people.

    void pair(Runnable back) {
        withHistory("Дело на двоих", back, messages -> {
            List<String> names = new java.util.ArrayList<>();
            for (JSONObject person : WthihCore.dossiers(messages)) {
                names.add(person.optString("name"));
            }
            if (names.size() < 2) {
                Toast.makeText(chat.context(), "Для дела на двоих нужны двое", Toast.LENGTH_SHORT).show();
                controller.goBack(back);
            } else if (names.size() == 2) {
                showPair(messages, names.get(0), names.get(1), back);
            } else {
                choose(messages, names, null, back);
            }
        });
    }

    private void choose(List<WthihCore.Msg> messages, List<String> names, String first, Runnable back) {
        LinearLayout layout = WthihPaper.column(chat.context());
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, first == null ? back : () -> choose(messages, names, null, back));
        title(layout, first == null ? "Кто первый?" : "И кто второй?");
        for (int i = 0; i < names.size() && i < 40; i++) {
            String name = names.get(i);
            if (name.equals(first)) {
                continue;
            }
            row(layout, "📁  " + name, () -> {
                leaving[0] = true;
                target.dismiss();
                if (first == null) {
                    choose(messages, names, name, back);
                } else {
                    showPair(messages, first, name, () -> choose(messages, names, first, back));
                }
            });
        }
        target.show();
    }

    private static TextView row(LinearLayout layout, String value, Runnable action) {
        TextView row = WthihPaper.text(layout, value, 20, WthihPaper.INK, WthihPaper.marck());
        row.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
        WthihPaper.clickable(row, WthihPaper.PAPER, 8, action);
        return row;
    }

    private void showPair(List<WthihCore.Msg> messages, String first, String second, Runnable back) {
        try {
            buildPair(messages, first, second, back);
        } catch (org.json.JSONException e) {
            FileLog.e(e);
        }
    }

    private void buildPair(List<WthihCore.Msg> messages, String first, String second, Runnable back) throws org.json.JSONException {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        JSONObject pair = WthihCore.pair(messages, first, second);
        String facts = WthihCore.pairFacts(pair);
        title(layout, "Дело на двоих");
        WthihPaper.text(layout, "По последним " + messages.size() + " сообщениям", 13, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
        JSONArray people = pair.getJSONArray("people");
        for (int i = 0; i < people.length(); i++) {
            JSONObject person = people.getJSONObject(i);
            LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
            WthihPaper.text(page, person.getString("name"), 22, WthihPaper.RED, WthihPaper.marck());
            WthihPaper.text(page, "Сообщений: " + person.getInt("count")
                    + "\nНачинал разговор: " + person.getInt("starts")
                    + "\nОбычно отвечает за: " + WthihCore.duration(person.getInt("reply"))
                    + "\nВопросов оставил без ответа: " + person.getInt("ignored"), 15, WthihPaper.INK, WthihPaper.mono());
        }
        LinearLayout conclusion = WthihPaper.column(context);
        layout.addView(conclusion, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final String[] text = {""};
        final Runnable[] ask = new Runnable[1];
        ask[0] = () -> {
            if (WthihStore.apiKey().isEmpty()) {
                Toast.makeText(context, "Сначала вставь ключ Gemini в настройках", Toast.LENGTH_LONG).show();
                return;
            }
            StringBuilder both = new StringBuilder();
            int taken = 0;
            for (int i = messages.size() - 1; i >= 0 && taken < 150; i--) {
                WthihCore.Msg m = messages.get(i);
                if (m.sender.equals(first) || m.sender.equals(second)) {
                    both.insert(0, WthihCore.transcript(java.util.Collections.singletonList(m)));
                    taken++;
                }
            }
            WthihEngine.Job job = WthihEngine.pair(controller.chatKey(), facts, both.toString(), new WthihEngine.Verdict() {
                @Override
                public void onVerdict(JSONObject result) {
                    controller.busy(false);
                    text[0] = result.optString("conclusion").trim();
                    conclusion.removeAllViews();
                    LinearLayout page = WthihPaper.page(conclusion, WthihPaper.BADGE);
                    WthihPaper.text(page, "Заключение", 15, WthihPaper.GOLD, WthihPaper.stamp());
                    WthihPaper.text(page, text[0], 20, WthihPaper.PAPER, WthihPaper.hand());
                }

                @Override
                public void onError(String message) {
                    controller.busy(false);
                    conclusion.removeAllViews();
                    WthihPaper.text(conclusion, message, 15, WthihPaper.RED, null);
                    WthihPaper.button(conclusion, "Попробовать ещё раз", WthihPaper.BADGE, ask[0]);
                }
            });
            if (job == null) {
                Toast.makeText(context, "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
                return;
            }
            controller.busy(true);
            conclusion.removeAllViews();
            WthihPaper.text(conclusion, "Сравниваю показания…", 22, WthihPaper.INK, WthihPaper.hand()).setGravity(Gravity.CENTER);
        };
        WthihPaper.button(conclusion, "Ехидное заключение (1 запрос)", WthihPaper.BADGE, ask[0]);
        WthihPaper.button(layout, "Отправить текстом", WthihPaper.RED, () -> {
            leaving[0] = true;
            target.dismiss();
            chat.share("👥 Дело на двоих\n\n" + facts + (text[0].isEmpty() ? "" : "\n\n" + text[0]));
        });
        target.show();
    }

    // Asking the whole archive.

    void archive(Runnable back) {
        if (WthihStore.apiKey().isEmpty()) {
            controller.showSettings(() -> archive(back));
            return;
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        final boolean[] leaving = new boolean[1];
        final WthihEngine.Job[] job = new WthihEngine.Job[1];
        target.setOnDismissListener((android.content.DialogInterface.OnDismissListener) d -> {
            if (job[0] != null) {
                job[0].cancel();
                controller.busy(false);
            }
            if (!leaving[0]) {
                controller.goBack(back);
            }
        });
        title(layout, "Спросить архив");
        WthihPaper.text(layout, "Ищу по всей переписке. Один вопрос стоит 2 запроса.", 13, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
        // Ordinary: Telegram's search. Own archive: the downloaded history, with endings and typos.
        // Smart: the same archive searched by meaning.
        LinearLayout modes = new LinearLayout(context);
        modes.setPadding(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8), 0);
        layout.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final int[] picked = {WthihStore.searchMode()};
        final TextView[] chips = new TextView[3];
        LinearLayout hint = WthihPaper.column(context);
        layout.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        Runnable mode = () -> {
            for (int i = 0; i < chips.length; i++) {
                WthihArchiveScreens.select(chips[i], picked[0] == i);
            }
            hint.removeAllViews();
            if (picked[0] == WthihEngine.SEARCH_TELEGRAM) {
                return;
            }
            JSONObject meta = WthihArchive.meta(chat.account(), chat.dialogId());
            String state = meta == null ? "Этот чат ещё не скачан."
                    : "В архиве " + meta.optInt("count") + " сообщений" + (meta.optBoolean("done") ? "." : ", скачан не до конца.");
            if (meta != null && picked[0] == WthihEngine.SEARCH_SMART) {
                int pieces = WthihSmart.pieceCount(chat.account(), chat.dialogId());
                state = pieces == 0 ? "Умный поиск для этого чата ещё не подготовлен."
                        : "Умный поиск: " + pieces + " кусков, " + WthihSmart.pictureCount(chat.account(), chat.dialogId()) + " фото.";
            }
            WthihPaper.text(hint, state, 13, WthihPaper.RED, WthihPaper.mono()).setGravity(Gravity.CENTER);
            WthihPaper.link(hint, "Открыть архив", () -> {
                leaving[0] = true;
                target.dismiss();
                new WthihArchiveScreens(controller, chat).home(() -> archive(back));
            });
        };
        String[] labels = {"Обычный", "Мой архив", "Умный"};
        for (int i = 0; i < labels.length; i++) {
            final int value = i;
            chips[i] = WthihArchiveScreens.chip(modes, labels[i], () -> {
                picked[0] = value;
                WthihStore.prefs().edit().putInt("search_mode", value).apply();
                mode.run();
            });
        }
        mode.run();
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        android.widget.EditText input = new android.widget.EditText(context);
        input.setHint("Когда договаривались про дачу?");
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(WthihPaper.INK);
        input.setHintTextColor(WthihPaper.SOFT);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        page.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 0));
        TextView ask = WthihPaper.button(page, "Найти", WthihPaper.BADGE, () -> { });
        LinearLayout answers = WthihPaper.column(context);
        layout.addView(answers, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Set by "Подробнее" for one run of the search.
        final boolean[] more = new boolean[1];
        final Runnable[] again = new Runnable[1];
        Runnable send = () -> {
            final boolean detailed = more[0] || WthihStore.detailed();
            more[0] = false;
            String question = input.getText().toString().trim();
            if (question.isEmpty() || job[0] != null) {
                return;
            }
            if (picked[0] != WthihEngine.SEARCH_TELEGRAM && WthihArchive.meta(chat.account(), chat.dialogId()) == null) {
                Toast.makeText(context, "Сначала скачай этот чат в архив", Toast.LENGTH_SHORT).show();
                return;
            }
            if (picked[0] == WthihEngine.SEARCH_SMART && !WthihSmart.indexed(chat.account(), chat.dialogId())) {
                Toast.makeText(context, "Сначала подготовь умный поиск: Архив → Умный поиск", Toast.LENGTH_LONG).show();
                return;
            }
            LinearLayout block = WthihPaper.page(answers, WthihPaper.PAPER);
            answers.removeView(block);
            answers.addView(block, 0);
            WthihPaper.text(block, "— " + question, 13, WthihPaper.RED, WthihPaper.mono());
            TextView answer = WthihPaper.text(block, "Копаюсь в архиве…", 15, WthihPaper.INK, WthihPaper.mono());
            job[0] = WthihEngine.archive(chat.account(), chat.dialogId(), chat.topicId(), question, picked[0], detailed, new WthihEngine.Verdict() {
                @Override
                public void onVerdict(JSONObject result) {
                    job[0] = null;
                    controller.busy(false);
                    input.setText("");
                    String value = result.optString("answer");
                    answer.setText(value);
                    answer.setTextIsSelectable(true);
                    if (!detailed) {
                        WthihPaper.link(block, "📖 Подробнее", () -> {
                            if (job[0] != null) {
                                return;
                            }
                            answers.removeView(block);
                            more[0] = true;
                            input.setText(question);
                            again[0].run();
                        });
                    }
                    JSONArray evidence = result.optJSONArray("evidence");
                    for (int i = 0; evidence != null && i < evidence.length(); i++) {
                        JSONObject item = evidence.optJSONObject(i);
                        TextView view = row(block, item.optString("who") + "\n" + item.optString("text"), () -> {
                            leaving[0] = true;
                            target.dismiss();
                            chat.scrollTo(item.optInt("id"));
                        });
                        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 13);
                        view.setTypeface(null);
                        view.setBackgroundColor(0xffefe2c6);
                        WthihArchiveScreens.preview(block, item.optString("photo"), item.optString("preview"));
                    }
                    JSONArray photos = result.optJSONArray("photos");
                    if (photos != null && photos.length() > 0) {
                        WthihPaper.text(block, "Похожие по смыслу фото (тап — к сообщению):", 13, WthihPaper.SOFT, WthihPaper.mono());
                    }
                    for (int i = 0; photos != null && i < photos.length(); i++) {
                        JSONObject item = photos.optJSONObject(i);
                        LinearLayout holder = WthihPaper.column(context);
                        block.addView(holder, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                        WthihArchiveScreens.preview(holder, item.optString("photo"), "");
                        View image = holder.getChildAt(0);
                        if (image != null) {
                            image.setOnClickListener(v -> WthihPaper.once(() -> {
                                leaving[0] = true;
                                target.dismiss();
                                chat.scrollTo(item.optInt("id"));
                            }));
                        }
                    }
                }

                @Override
                public void onError(String message) {
                    job[0] = null;
                    controller.busy(false);
                    answer.setText(message);
                }
            });
            if (job[0] == null) {
                answer.setText("Уже разбираю — дождись или отмени");
                return;
            }
            controller.busy(true);
            AndroidUtilities.hideKeyboard(input);
        };
        again[0] = send;
        ask.setOnClickListener(v -> send.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            send.run();
            return true;
        });
        target.show();
    }

    // Three replies to a message.

    /** "Ordinary / Smart" under the title of the replies window; another choice asks again. */
    private void replyModes(LinearLayout layout, BottomSheet target, int messageId) {
        LinearLayout modes = new LinearLayout(chat.context());
        modes.setGravity(Gravity.CENTER);
        layout.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        boolean smart = WthihStore.smartReply();
        for (boolean value : new boolean[]{false, true}) {
            WthihArchiveScreens.select(WthihArchiveScreens.chip(modes, value ? "Умный" : "Обычный", () -> {
                if (value != WthihStore.smartReply()) {
                    WthihStore.prefs().edit().putBoolean("smart_reply", value).apply();
                    target.dismiss();
                    replies(messageId);
                }
            }), value == smart);
        }
    }

    /** One smart reply with the long gist, asked for by its link. */
    private boolean longGist;

    void replies(int messageId) {
        if (WthihStore.apiKey().isEmpty()) {
            controller.showSettings(() -> replies(messageId));
            return;
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        final boolean smart = WthihStore.smartReply();
        final boolean detailed = longGist || WthihStore.detailed();
        longGist = false;
        WthihEngine.Verdict verdict = new WthihEngine.Verdict() {
            @Override
            public void onVerdict(JSONObject result) {
                controller.busy(false);
                if (!target.isShowing()) {
                    if (!controller.destroyed()) {
                        Toast.makeText(context, "Ответы готовы: открой их ещё раз, это бесплатно", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                layout.removeAllViews();
                title(layout, "Что ответить?");
                replyModes(layout, target, messageId);
                if (!result.optString("gist").isEmpty()) {
                    LinearLayout page = WthihPaper.page(layout, 0xffefe2c6);
                    WthihPaper.text(page, "Суть · прочитано " + result.optInt("read"), 14, WthihPaper.RED, WthihPaper.stamp());
                    WthihPaper.text(page, result.optString("gist"), 15, WthihPaper.INK, null);
                    if (!detailed) {
                        WthihPaper.link(layout, "📖 Подробнее о сути", () -> {
                            longGist = true;
                            target.dismiss();
                            replies(messageId);
                        });
                    }
                }
                for (String[] kind : WthihCore.REPLIES) {
                    String value = result.optString(kind[0]);
                    if (value.isEmpty()) {
                        continue;
                    }
                    LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
                    WthihPaper.text(page, kind[1], 14, WthihPaper.RED, WthihPaper.stamp());
                    TextView text = WthihPaper.text(page, value, 17, WthihPaper.INK, null);
                    android.view.View.OnClickListener insert = v -> WthihPaper.once(() -> {
                        target.dismiss();
                        chat.reply(messageId, value);
                    });
                    page.setOnClickListener(insert);
                    text.setOnClickListener(insert);
                }
                WthihPaper.text(layout, "Тап вставит текст в поле ввода. Сам ничего не отправится.", 12, WthihPaper.SOFT, WthihPaper.mono())
                        .setGravity(Gravity.CENTER);
            }

            @Override
            public void onError(String message) {
                controller.busy(false);
                layout.removeAllViews();
                WthihPaper.text(layout, "Не получилось", 22, WthihPaper.RED, WthihPaper.stamp());
                WthihPaper.text(layout, message, 15, WthihPaper.INK, null);
                replyModes(layout, target, messageId);
            }
        };
        WthihEngine.Job job = smart
                ? WthihEngine.smartReply(chat.account(), chat.dialogId(), chat.topicId(), messageId, detailed, verdict)
                : WthihEngine.replies(chat.account(), chat.dialogId(), chat.topicId(), messageId, verdict);
        if (job == null) {
            Toast.makeText(context, "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
            return;
        }
        controller.busy(true);
        title(layout, "Что ответить?");
        waiting(layout, target, job, smart ? "Вчитываюсь в последнюю тысячу…" : "Подбираю слова…");
        target.show();
    }

    // The morning briefing on all unread chats.

    private static final int BRIEF_CHATS = 10;

    void brief(Runnable back) {
        if (WthihStore.apiKey().isEmpty()) {
            controller.showSettings(() -> brief(back));
            return;
        }
        int account = chat.account();
        MessagesController messages = MessagesController.getInstance(account);
        List<TLRPC.Dialog> unread = new java.util.ArrayList<>();
        for (TLRPC.Dialog dialog : messages.getAllDialogs()) {
            if (dialog instanceof TLRPC.TL_dialogFolder || dialog.unread_count <= 0 || dialog.id == 0
                    || DialogObject.isEncryptedDialog(dialog.id) || messages.isPeerNoForwards(dialog.id)
                    || dialog.id == UserConfig.getInstance(account).getClientUserId()) {
                continue;
            }
            unread.add(dialog);
        }
        if (unread.isEmpty()) {
            Toast.makeText(chat.context(), "Непрочитанных чатов нет", Toast.LENGTH_SHORT).show();
            controller.goBack(back);
            return;
        }
        java.util.Collections.sort(unread, (a, b) -> b.last_message_date - a.last_message_date);
        int total = unread.size();
        int count = Math.min(total, BRIEF_CHATS);
        long[] ids = new long[count];
        int[] readMax = new int[count];
        String[] titles = new String[count];
        for (int i = 0; i < count; i++) {
            ids[i] = unread.get(i).id;
            readMax[i] = unread.get(i).read_inbox_max_id;
            if (ids[i] > 0) {
                titles[i] = UserObject.getUserName(messages.getUser(ids[i]));
            } else {
                TLRPC.Chat group = messages.getChat(-ids[i]);
                titles[i] = group != null ? group.title : "Чат";
            }
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = sheet(layout);
        boolean[] leaving = controller.returnTo(target, back);
        WthihEngine.Job job = WthihEngine.brief(account, ids, readMax, titles, new WthihEngine.Verdict() {
            @Override
            public void onVerdict(JSONObject result) {
                controller.busy(false);
                if (!target.isShowing()) {
                    return;
                }
                layout.removeAllViews();
                title(layout, "Сводка");
                if (total > count) {
                    WthihPaper.text(layout, "Самые свежие " + count + " из " + total + " чатов", 13, WthihPaper.SOFT, WthihPaper.mono())
                            .setGravity(Gravity.CENTER);
                }
                JSONArray chats = result.optJSONArray("chats");
                for (int i = 0; chats != null && i < chats.length(); i++) {
                    JSONObject item = chats.optJSONObject(i);
                    int number = item.optInt("number") - 1;
                    if (number < 0 || number >= count) {
                        continue;
                    }
                    boolean important = item.optBoolean("important");
                    LinearLayout page = WthihPaper.page(layout, important ? WthihPaper.PAPER : 0xffefe2c6);
                    TextView name = WthihPaper.text(page, (important ? "❗️ " : "💬 ") + titles[number], 20,
                            important ? WthihPaper.RED : WthihPaper.INK, WthihPaper.marck());
                    TextView line = WthihPaper.text(page, item.optString("line"), 19, WthihPaper.INK, WthihPaper.hand());
                    android.view.View.OnClickListener open = v -> WthihPaper.once(() -> {
                        leaving[0] = true;
                        target.dismiss();
                        chat.openChat(ids[number]);
                    });
                    page.setOnClickListener(open);
                    name.setOnClickListener(open);
                    line.setOnClickListener(open);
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
            Toast.makeText(context, "Сводка уже готовится", Toast.LENGTH_SHORT).show();
            controller.goBack(back);
            return;
        }
        controller.busy(true);
        title(layout, "Сводка");
        waiting(layout, target, job, "Обхожу чаты: " + count + "…");
        target.show();
    }
}
