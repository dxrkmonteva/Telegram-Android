package org.telegram.ui.Wthih;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** The archive windows: what is saved, choosing chats and dates, the estimate and the progress. */
final class WthihArchiveScreens {

    private static final String[] FILTERS = {"Все", "Личные", "Группы", "Каналы"};
    private static final int[] SHARP = {0, 50, 200, 500};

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
        final int account = chat.account();
        final boolean busy = WthihArchive.running();
        TextView status = WthihPaper.text(layout, WthihArchive.status(), 20, WthihPaper.RED, WthihPaper.hand());
        status.setGravity(Gravity.CENTER);
        List<JSONObject> chats = WthihArchive.chats(account);
        if (chats.isEmpty() && !busy) {
            note(layout, "Пока пусто. Скачай чаты, и по ним можно будет искать.");
        }
        List<WthihArchive.Plan> unfinished = new ArrayList<>();
        List<WthihArchive.Plan> all = new ArrayList<>();
        for (JSONObject meta : chats) {
            long dialog = meta.optLong("dialog");
            WthihArchive.Plan plan = WthihArchive.Plan.of(meta);
            all.add(plan);
            if (!meta.optBoolean("done")) {
                unfinished.add(plan);
            }
            row(layout, (meta.optBoolean("done") ? "📁 " : "⏳ ") + meta.optString("title") + "\n" + meta.optInt("count")
                    + " сообщений · " + WthihSearch.size(WthihArchive.diskSize(account, dialog)), () -> {
                if (WthihArchive.running()) {
                    Toast.makeText(chat.context(), "Сначала поставь скачивание на паузу", Toast.LENGTH_SHORT).show();
                    return;
                }
                leaving[0] = true;
                target[0].dismiss();
                chatOptions(meta, back);
            });
        }
        Runnable reopen = () -> {
            leaving[0] = true;
            target[0].dismiss();
            home(back);
        };
        if (busy) {
            note(layout, "Не закрывай приложение. Если закроется, потом докачается с того же места.");
            WthihPaper.button(layout, "Пауза", WthihPaper.RED, () -> {
                WthihArchive.pause();
                reopen.run();
            });
            // The numbers move while the window is open.
            Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                if (!target[0].isShowing()) {
                    return;
                }
                if (WthihArchive.running()) {
                    status.setText(WthihArchive.status());
                    status.postDelayed(tick[0], 700);
                } else {
                    reopen.run();
                }
            };
            status.postDelayed(tick[0], 700);
        } else {
            WthihPaper.button(layout, "Добавить чаты", WthihPaper.RED, () -> {
                leaving[0] = true;
                target[0].dismiss();
                chooseChats(() -> home(back));
            });
            if (!unfinished.isEmpty()) {
                WthihPaper.button(layout, "Докачать (" + unfinished.size() + ")", WthihPaper.BADGE, () -> {
                    WthihArchive.start(account, unfinished, wifiOnly);
                    reopen.run();
                });
            }
            if (!all.isEmpty()) {
                WthihPaper.button(layout, "Добрать новое", WthihPaper.BADGE, () -> {
                    WthihArchive.start(account, all, wifiOnly);
                    reopen.run();
                });
            }
        }
        target[0].show();
    }

    private void chatOptions(JSONObject meta, Runnable back) {
        BottomSheet[] target = new BottomSheet[1];
        LinearLayout layout = window(meta.optString("title"), target);
        boolean[] leaving = controller.returnTo(target[0], () -> home(back));
        note(layout, meta.optInt("count") + " сообщений · чётких фото до " + meta.optInt("sharp"));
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
            chip[i] = chip(photos, value == 0 ? "Без чётких" : String.valueOf(value), () -> {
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
            int total = 0;
            final List<String> lines = new ArrayList<>();
            try {
                for (WthihArchive.Plan plan : plans) {
                    int count = WthihLoader.count(account, plan.dialogId, first, last, closed);
                    total += count;
                    lines.add(plan.title + " — " + count);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> counting.setText("Не получилось посчитать. Проверь интернет."));
                return;
            }
            final int messages = total;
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
                int full = Math.min(photos * plans.size(), messages / 5);
                WthihPaper.text(layout, "Всего " + messages + " сообщений\nВремя: " + WthihSearch.time(WthihSearch.seconds(messages, full))
                                + "\nМесто: примерно " + WthihSearch.size(WthihSearch.bytes(messages, full)),
                        22, WthihPaper.RED, WthihPaper.hand()).setGravity(Gravity.CENTER);
                note(layout, "Это прикидка. Не закрывай приложение, пока качается. Если закроется, докачается с того же места.");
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
