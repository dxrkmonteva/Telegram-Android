package org.telegram.ui.Wthih;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** The archive windows: what is saved, choosing chats and dates, the estimate and the progress. */
final class WthihArchiveScreens {

    private static final String[] FILTERS = {"Все", "Личные", "Группы", "Каналы"};
    private static final int[] SHARP = {0, 50, 200, 500, WthihArchive.ALL};

    private final WthihController controller;
    private final WthihController.Chat chat;

    // What is being chosen for the next download.
    private final Map<Long, String> chosen = new LinkedHashMap<>();
    private int filter, from, to, sharp = 50;
    private String dates = "за всё время";
    private boolean wifiOnly = true;

    WthihArchiveScreens(WthihController controller, WthihController.Chat chat) {
        this.controller = controller;
        this.chat = chat;
        wifiOnly = WthihStore.prefs().getBoolean("archive_wifi", true);
    }

    static TextView chip(LinearLayout row, String value, Runnable action) {
        TextView chip = new TextView(row.getContext());
        chip.setText(value);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        chip.setOnClickListener(v -> action.run());
        row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 4, 4, 4, 4));
        return chip;
    }

    static void select(TextView chip, boolean on) {
        chip.setTextColor(on ? WthihPaper.PAPER : WthihPaper.INK);
        chip.setBackground(WthihPaper.round(on ? WthihPaper.BADGE : 0xffefe2c6, 16));
    }

    /** The photo under a found message: the saved full copy, or the blurred preview. */
    static void preview(LinearLayout parent, String path, String stripped) {
        try {
            Bitmap bitmap = null;
            if (!path.isEmpty()) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                bitmap = BitmapFactory.decodeFile(path, options);
            }
            if (bitmap == null && !stripped.isEmpty()) {
                bitmap = ImageLoader.getStrippedPhotoBitmap(Base64.decode(stripped, Base64.NO_WRAP), "b");
            }
            if (bitmap != null) {
                ImageView view = new ImageView(parent.getContext());
                view.setImageBitmap(bitmap);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                parent.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 160, 18, 0, 18, 6));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private LinearLayout window(String title, BottomSheet[] sheet) {
        LinearLayout layout = WthihPaper.column(chat.context());
        sheet[0] = WthihPaper.sheet(chat.context(), chat.resources(), layout);
        WthihPaper.text(layout, title, 24, WthihPaper.INK, WthihPaper.stamp()).setGravity(Gravity.CENTER);
        return layout;
    }

    private static void note(LinearLayout layout, String value) {
        WthihPaper.text(layout, value, 13, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
    }

    private static TextView row(LinearLayout layout, String value, Runnable action) {
        TextView row = WthihPaper.text(layout, value, 16, WthihPaper.INK, null);
        row.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(3), AndroidUtilities.dp(12), AndroidUtilities.dp(3));
        WthihPaper.clickable(row, WthihPaper.PAPER, 8, action);
        return row;
    }

    // What is saved.

    void home(Runnable back) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window("Архив чатов", target);
        boolean[] leaving = controller.returnTo(target[0], back);
        LinearLayout body = WthihPaper.column(chat.context());
        layout.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final TextView[] status = new TextView[1], numbers = new TextView[1];
        final ProgressBar[] bar = new ProgressBar[1];
        final Map<Long, TextView> rows = new LinkedHashMap<>();
        final Map<Long, String> names = new LinkedHashMap<>();
        final boolean[] busy = new boolean[1];
        Runnable[] render = new Runnable[1], tick = new Runnable[1];

        Runnable update = () -> {
            status[0].setText(WthihArchive.status());
            WthihArchive.Progress progress = WthihArchive.progress();
            int[] preparing = WthihArchive.preparing();
            if (busy[0] && preparing != null) {
                numbers[0].setText("Готово " + preparing[0] + " из " + preparing[1] + "\nОсталось " + (preparing[1] - preparing[0]));
                bar[0].setProgress((int) (preparing[0] * 1000L / Math.max(1, preparing[1])));
                return;
            }
            if (!busy[0] || progress == null) {
                return;
            }
            String text = "Скачано " + progress.messages + " из " + progress.messagesTotal + " сообщений\nОсталось "
                    + (progress.messagesTotal - progress.messages);
            if (progress.photosTotal > 0) {
                text += "\nФото " + progress.photos + " из " + progress.photosTotal + ", осталось " + (progress.photosTotal - progress.photos);
            }
            numbers[0].setText(text + "\nЕщё " + WthihSearch.time(progress.secondsLeft));
            double all = progress.messagesTotal * WthihSearch.PER_MESSAGE + progress.photosTotal * WthihSearch.PER_PHOTO;
            double done = progress.messages * WthihSearch.PER_MESSAGE + progress.photos * WthihSearch.PER_PHOTO;
            bar[0].setProgress(all > 0 ? (int) (done * 1000 / all) : 0);
            for (Map.Entry<Long, int[]> entry : progress.chats.entrySet()) {
                TextView row = rows.get(entry.getKey());
                if (row != null) {
                    int[] c = entry.getValue();
                    row.setText("⏳ " + names.get(entry.getKey()) + "\n" + c[0] + " из " + Math.max(c[0], c[1])
                            + (c[3] > 0 ? " · фото " + c[2] + " из " + c[3] : ""));
                }
            }
        };

        render[0] = () -> {
            final int account = chat.account();
            busy[0] = WthihArchive.running();
            body.removeAllViews();
            rows.clear();
            names.clear();
            status[0] = WthihPaper.text(body, WthihArchive.status(), 20, WthihPaper.RED, WthihPaper.hand());
            status[0].setGravity(Gravity.CENTER);
            if (busy[0]) {
                numbers[0] = WthihPaper.text(body, "", 15, WthihPaper.INK, WthihPaper.mono());
                numbers[0].setGravity(Gravity.CENTER);
                bar[0] = new ProgressBar(chat.context(), null, android.R.attr.progressBarStyleHorizontal);
                bar[0].setMax(1000);
                bar[0].setProgressTintList(ColorStateList.valueOf(WthihPaper.RED));
                body.addView(bar[0], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 14, 20, 4, 20, 8));
            }
            List<JSONObject> chats = WthihArchive.chats(account);
            if (chats.isEmpty() && !busy[0]) {
                note(body, "Пока пусто. Скачай чаты, и по ним можно будет искать.");
            }
            List<WthihArchive.Plan> unfinished = new ArrayList<>();
            List<WthihArchive.Plan> all = new ArrayList<>();
            for (JSONObject meta : chats) {
                long dialog = meta.optLong("dialog");
                WthihArchive.Plan plan = WthihArchive.Plan.of(meta);
                all.add(plan);
                boolean done = meta.optBoolean("done");
                if (!done) {
                    unfinished.add(plan);
                }
                String line = (done ? "📁 " : "⏳ ") + meta.optString("title") + "\n" + meta.optInt("count") + " сообщений";
                if (!done && meta.optInt("total") > 0) {
                    line += " из " + meta.optInt("total");
                }
                // Counting thousands of photo files is not for every tick.
                if (!busy[0]) {
                    line += " · " + WthihSearch.size(WthihArchive.diskSize(account, dialog));
                }
                names.put(dialog, meta.optString("title"));
                rows.put(dialog, row(body, line, () -> {
                    if (WthihArchive.running()) {
                        Toast.makeText(chat.context(), "Сначала поставь скачивание на паузу", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    leaving[0] = true;
                    target[0].dismiss();
                    chatOptions(meta, back);
                }));
            }
            if (busy[0]) {
                note(body, "Можно выйти из приложения: скачивание идёт в фоне, прогресс виден в уведомлении.");
                WthihPaper.button(body, "Пауза", WthihPaper.RED, () -> {
                    WthihArchive.pause();
                    render[0].run();
                });
            } else {
                WthihPaper.button(body, "Добавить чаты", WthihPaper.RED, () -> {
                    leaving[0] = true;
                    target[0].dismiss();
                    chooseChats(() -> home(back));
                });
                if (!unfinished.isEmpty()) {
                    WthihPaper.button(body, "Докачать (" + unfinished.size() + ")", WthihPaper.BADGE, () -> {
                        WthihArchive.start(account, unfinished, wifiOnly);
                        render[0].run();
                    });
                }
                if (!all.isEmpty()) {
                    WthihPaper.button(body, "🧠 Умный поиск", WthihPaper.RED, () -> {
                        leaving[0] = true;
                        target[0].dismiss();
                        smart(() -> home(back));
                    });
                    WthihPaper.button(body, "Добрать новое", WthihPaper.BADGE, () -> {
                        WthihArchive.start(account, all, wifiOnly);
                        render[0].run();
                    });
                }
            }
            update.run();
        };

        // The numbers move while the window is open.
        tick[0] = () -> {
            if (leaving[0] || !target[0].isShowing()) {
                return;
            }
            if (busy[0] != WthihArchive.running()) {
                render[0].run();
            } else if (busy[0]) {
                update.run();
            }
            body.postDelayed(tick[0], 700);
        };
        render[0].run();
        target[0].show();
        body.postDelayed(tick[0], 700);
    }

    // The meaning index.

    private void smart(Runnable back) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window("Умный поиск", target);
        boolean[] leaving = controller.returnTo(target[0], back);
        note(layout, "Ищет по смыслу, а не по словам. Тексты (и фото, если включить) отправляются в Google Gemini. "
                + "Бесплатный дневной лимит небольшой: большие чаты готовятся за несколько дней, новое раньше старого.");
        LinearLayout body = WthihPaper.column(chat.context());
        layout.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final int account = chat.account();
        final Set<Long> picked = new LinkedHashSet<>();
        if (WthihArchive.meta(account, chat.dialogId()) != null) {
            picked.add(chat.dialogId());
        }
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            body.removeAllViews();
            boolean channels = WthihStore.prefs().getBoolean("smart_channels", false);
            boolean photos = WthihStore.prefs().getBoolean("smart_photos", false);
            int limit = WthihStore.prefs().getInt("smart_photo_count", 200);
            LinearLayout switches = chips(body);
            select(chip(switches, (channels ? "✅" : "⬜️") + " Каналы тоже", () -> {
                WthihStore.prefs().edit().putBoolean("smart_channels", !channels).apply();
                render[0].run();
            }), false);
            select(chip(switches, (photos ? "✅" : "⬜️") + " Искать и по фото", () -> {
                WthihStore.prefs().edit().putBoolean("smart_photos", !photos).apply();
                render[0].run();
            }), false);
            if (photos) {
                note(body, "Сколько последних фото в каждом чате (из скачанных чётких):");
                LinearLayout counts = chips(body);
                for (int value : SHARP) {
                    if (value > 0) {
                        select(chip(counts, value == WthihArchive.ALL ? "Все" : String.valueOf(value), () -> {
                            WthihStore.prefs().edit().putInt("smart_photo_count", value).apply();
                            render[0].run();
                        }), value == limit);
                    }
                }
            }
            for (JSONObject meta : WthihArchive.chats(account)) {
                long id = meta.optLong("dialog");
                if (!channels && kind(id) == 3) {
                    picked.remove(id);
                    continue;
                }
                int pieces = WthihSmart.pieceCount(account, id), pictures = WthihSmart.pictureCount(account, id);
                String state = pieces == 0 && pictures == 0 ? "не готов"
                        : pieces + " кусков" + (pictures > 0 ? ", " + pictures + " фото" : "");
                row(body, (picked.contains(id) ? "✅ " : "⬜️ ") + meta.optString("title") + "\n" + state, () -> {
                    if (!picked.remove(id)) {
                        picked.add(id);
                    }
                    render[0].run();
                });
            }
            WthihPaper.button(body, "Подготовить (" + picked.size() + ")", WthihPaper.RED, () -> {
                if (picked.isEmpty()) {
                    Toast.makeText(chat.context(), "Отметь хотя бы один чат", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (WthihStore.apiKey().isEmpty()) {
                    Toast.makeText(chat.context(), "Сначала впиши ключ Gemini в настройках", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (WthihArchive.running()) {
                    Toast.makeText(chat.context(), "Уже что-то качается", Toast.LENGTH_SHORT).show();
                    return;
                }
                WthihArchive.prepare(account, new ArrayList<>(picked), photos ? limit : 0, wifiOnly);
                target[0].dismiss();
            });
        };
        render[0].run();
        target[0].show();
    }

    private void chatOptions(JSONObject meta, Runnable back) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window(meta.optString("title"), target);
        boolean[] leaving = controller.returnTo(target[0], () -> home(back));
        int keep = meta.optInt("sharp");
        note(layout, meta.optInt("count") + " сообщений · чётких фото " + (keep == WthihArchive.ALL ? "все" : "до " + keep));
        if (keep != WthihArchive.ALL) {
            WthihPaper.button(layout, "Докачать все чёткие фото", WthihPaper.BADGE, () -> {
                WthihArchive.Plan plan = new WthihArchive.Plan(meta.optLong("dialog"), meta.optString("title"),
                        meta.optInt("from"), meta.optInt("to"), WthihArchive.ALL);
                WthihArchive.start(chat.account(), Collections.singletonList(plan), wifiOnly);
                target[0].dismiss();
            });
        }
        WthihPaper.button(layout, "Открыть чат", WthihPaper.BADGE, () -> {
            leaving[0] = true;
            target[0].dismiss();
            chat.openChat(meta.optLong("dialog"));
        });
        final boolean[] sure = new boolean[1];
        TextView[] delete = new TextView[1];
        delete[0] = WthihPaper.button(layout, "Удалить из архива", WthihPaper.RED, () -> {
            if (!sure[0]) {
                sure[0] = true;
                delete[0].setText("Точно удалить? Нажми ещё раз");
                return;
            }
            WthihArchive.delete(chat.account(), meta.optLong("dialog"));
            target[0].dismiss();
        });
        target[0].show();
    }

    // Choosing.

    private List<TLRPC.Dialog> available() {
        int account = chat.account();
        MessagesController messages = MessagesController.getInstance(account);
        List<TLRPC.Dialog> result = new ArrayList<>();
        for (TLRPC.Dialog dialog : messages.getAllDialogs()) {
            if (dialog instanceof TLRPC.TL_dialogFolder || dialog.id == 0 || DialogObject.isEncryptedDialog(dialog.id)
                    || messages.isPeerNoForwards(dialog.id)) {
                continue;
            }
            result.add(dialog);
        }
        return result;
    }

    private String title(long dialogId) {
        int account = chat.account();
        MessagesController messages = MessagesController.getInstance(account);
        if (dialogId == UserConfig.getInstance(account).getClientUserId()) {
            return "Избранное";
        }
        if (dialogId > 0) {
            return UserObject.getUserName(messages.getUser(dialogId));
        }
        TLRPC.Chat group = messages.getChat(-dialogId);
        return group != null ? group.title : "Чат";
    }

    /** 1 private, 2 group, 3 channel. */
    private int kind(long dialogId) {
        if (dialogId > 0) {
            return 1;
        }
        TLRPC.Chat group = MessagesController.getInstance(chat.account()).getChat(-dialogId);
        return group != null && group.broadcast && !group.megagroup ? 3 : 2;
    }

    private void chooseChats(Runnable back) {
        Context context = chat.context();
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window("Что скачать?", target);
        boolean[] leaving = controller.returnTo(target[0], back);

        LinearLayout filters = chips(layout);
        LinearLayout list = WthihPaper.column(context);
        layout.addView(list, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView[] chip = new TextView[FILTERS.length];
        TextView[] next = new TextView[1];
        List<TLRPC.Dialog> dialogs = available();
        final int[] shown = {40};
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            for (int i = 0; i < chip.length; i++) {
                select(chip[i], i == filter);
            }
            list.removeAllViews();
            int count = 0;
            for (TLRPC.Dialog dialog : dialogs) {
                if (filter != 0 && kind(dialog.id) != filter) {
                    continue;
                }
                if (++count > shown[0]) {
                    WthihPaper.link(list, "Показать ещё", () -> {
                        shown[0] += 60;
                        render[0].run();
                    });
                    break;
                }
                long id = dialog.id;
                String name = title(id);
                TextView[] row = new TextView[1];
                row[0] = row(list, (chosen.containsKey(id) ? "✅ " : "⬜️ ") + name, () -> { });
                row[0].setOnClickListener(v -> {
                    if (chosen.remove(id) == null) {
                        chosen.put(id, name);
                    }
                    row[0].setText((chosen.containsKey(id) ? "✅ " : "⬜️ ") + name);
                    next[0].setText("Дальше (" + chosen.size() + ")");
                });
            }
        };
        for (int i = 0; i < FILTERS.length; i++) {
            final int index = i;
            chip[i] = chip(filters, FILTERS[i], () -> {
                filter = index;
                shown[0] = 40;
                render[0].run();
            });
        }
        next[0] = WthihPaper.button(layout, "Дальше (" + chosen.size() + ")", WthihPaper.RED, () -> {
            if (chosen.isEmpty()) {
                Toast.makeText(context, "Отметь хотя бы один чат", Toast.LENGTH_SHORT).show();
                return;
            }
            leaving[0] = true;
            target[0].dismiss();
            options(() -> chooseChats(back), back);
        });
        // The button stays above the long list.
        layout.removeView(next[0]);
        layout.addView(next[0], 2);
        render[0].run();
        target[0].show();
    }

    private static LinearLayout chips(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(parent.getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setPadding(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8), 0);
        scroll.addView(row);
        parent.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return row;
    }

    private void options(Runnable back, Runnable done) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window("Как скачать?", target);
        boolean[] leaving = controller.returnTo(target[0], back);

        note(layout, "Даты: " + dates);
        LinearLayout period = chips(layout);
        select(chip(period, "Всё время", () -> {
            from = to = 0;
            dates = "за всё время";
            leaving[0] = true;
            target[0].dismiss();
            options(back, done);
        }), from == 0 && to == 0);
        select(chip(period, "Выбрать даты", () -> {
            leaving[0] = true;
            target[0].dismiss();
            new WthihExtras(controller, chat).calendar(() -> options(back, done), "Готово", (first, last) -> {
                Calendar end = (Calendar) last.clone();
                end.add(Calendar.DAY_OF_MONTH, 1);
                Calendar now = Calendar.getInstance();
                from = (int) (first.getTimeInMillis() / 1000);
                // A range that reaches today stays open, so new messages can be added later.
                to = end.after(now) ? 0 : (int) (end.getTimeInMillis() / 1000);
                dates = android.text.format.DateFormat.format("dd.MM.yyyy", first) + " – " + android.text.format.DateFormat.format("dd.MM.yyyy", last);
                options(back, done);
            });
        }), from != 0 || to != 0);

        note(layout, "Чёткие фото: последние в каждом чате (остальные мутные)");
        LinearLayout photos = chips(layout);
        TextView[] chip = new TextView[SHARP.length];
        for (int i = 0; i < SHARP.length; i++) {
            final int value = SHARP[i];
            chip[i] = chip(photos, value == 0 ? "Без чётких" : value == WthihArchive.ALL ? "Все" : String.valueOf(value), () -> {
                sharp = value;
                for (int k = 0; k < SHARP.length; k++) {
                    select(chip[k], SHARP[k] == sharp);
                }
            });
            select(chip[i], value == sharp);
        }

        LinearLayout network = chips(layout);
        TextView[] wifi = new TextView[1];
        wifi[0] = chip(network, wifiOnly ? "✅ Только по Wi-Fi" : "⬜️ Только по Wi-Fi", () -> {
            wifiOnly = !wifiOnly;
            WthihStore.prefs().edit().putBoolean("archive_wifi", wifiOnly).apply();
            wifi[0].setText(wifiOnly ? "✅ Только по Wi-Fi" : "⬜️ Только по Wi-Fi");
        });
        select(wifi[0], false);

        WthihPaper.button(layout, "Оценить", WthihPaper.RED, () -> {
            leaving[0] = true;
            target[0].dismiss();
            estimate(() -> options(back, done), done);
        });
        target[0].show();
    }

    private void estimate(Runnable back, Runnable done) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window("Сколько это займёт", target);
        boolean[] leaving = controller.returnTo(target[0], back);
        TextView counting = WthihPaper.text(layout, "Считаю сообщения…", 22, WthihPaper.INK, WthihPaper.hand());
        counting.setGravity(Gravity.CENTER);
        final int account = chat.account();
        final int first = from, last = to, photos = sharp;
        final List<WthihArchive.Plan> plans = new ArrayList<>();
        for (Map.Entry<Long, String> entry : chosen.entrySet()) {
            plans.add(new WthihArchive.Plan(entry.getKey(), entry.getValue(), first, last, photos));
        }
        AtomicBoolean closed = new AtomicBoolean();
        counting.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(android.view.View v) {
            }

            @Override
            public void onViewDetachedFromWindow(android.view.View v) {
                closed.set(true);
            }
        });
        target[0].show();
        new Thread(() -> {
            int total = 0, full = 0;
            final List<String> lines = new ArrayList<>();
            try {
                for (WthihArchive.Plan plan : plans) {
                    int count = WthihLoader.count(account, plan.dialogId, first, last, closed);
                    total += count;
                    int pictures = photos > 0 ? Math.min(photos, WthihLoader.countPhotos(account, plan.dialogId, first, last, closed)) : 0;
                    full += pictures;
                    lines.add(plan.title + " — " + count + (pictures > 0 ? ", чётких фото " + pictures : ""));
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> counting.setText("Не получилось посчитать. Проверь интернет."));
                return;
            }
            final int messages = total, pictures = full;
            AndroidUtilities.runOnUIThread(() -> {
                if (!target[0].isShowing()) {
                    return;
                }
                layout.removeView(counting);
                LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
                for (String line : lines) {
                    WthihPaper.text(page, line, 14, WthihPaper.INK, WthihPaper.mono());
                }
                // Each chat keeps at most the chosen number of full photos, and not more than it has.
                long need = WthihSearch.bytes(messages, pictures), free = chat.context().getFilesDir().getUsableSpace();
                WthihPaper.text(layout, "Всего " + messages + " сообщений\nВремя: " + WthihSearch.time(WthihSearch.seconds(messages, pictures))
                                + "\nМесто: примерно " + WthihSearch.size(need) + "\nСвободно: " + WthihSearch.size(free),
                        22, WthihPaper.RED, WthihPaper.hand()).setGravity(Gravity.CENTER);
                if (need > free - 500_000_000L) {
                    note(layout, "⚠️ Места может не хватить. Выбери меньше фото или дат.");
                }
                note(layout, "Это прикидка. Можно выйти из приложения, скачивание продолжится в фоне.");
                WthihPaper.button(layout, "Скачать", WthihPaper.RED, () -> {
                    if (WthihArchive.running()) {
                        Toast.makeText(chat.context(), "Уже что-то качается", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    WthihArchive.start(account, plans, wifiOnly);
                    chosen.clear();
                    leaving[0] = true;
                    target[0].dismiss();
                    done.run();
                });
            });
        }, "wthih-count").start();
    }
}
