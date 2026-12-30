package org.telegram.ui.Wthih;

import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Ties the button, menus and sheet to one open chat. */
public class WthihController {

    public interface Chat {
        Context context();
        int account();
        long dialogId();
        long topicId();
        Theme.ResourcesProvider resources();
        void scrollTo(int messageId);
        void share(String text);
        void sendImage(String path, String caption);
        String title();
        /** Bottom edge, in the content view's coordinates, that the button must stay above. */
        int bottomLimit();
        int topLimit();
        boolean hidden();
    }

    private final Chat chat;
    private final int readMaxId;
    private WthihButton button;
    private WthihSheet sheet;
    private int fromId;
    private boolean destroyed;

    public WthihController(Chat chat, int readMaxId) {
        this.chat = chat;
        this.readMaxId = readMaxId;
    }

    public void attach(FrameLayout parent, int index) {
        button = new WthihButton(chat.context(), chat.resources(), this::onTap, this::showMenu);
        parent.addView(button, index, LayoutHelper.createFrame(52, 52, android.view.Gravity.LEFT | android.view.Gravity.TOP));
        final ViewTreeObserver.OnPreDrawListener follow = () -> {
            int visibility = chat.hidden() ? View.GONE : View.VISIBLE;
            if (button.getVisibility() != visibility) {
                button.setVisibility(visibility);
            }
            button.place(chat.topLimit(), chat.bottomLimit() - button.getHeight() - AndroidUtilities.dp(8));
            return true;
        };
        // Listen only while on screen, so closed chats do not keep being called.
        button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnPreDrawListener(follow);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(follow);
            }
        });
        WthihEngine.Job job = WthihEngine.running(chatKey());
        if (job != null) {
            job.listener = listener(null);
            busy(true);
        }
    }

    /** Plays the intro the first time, then goes on. */
    private void intro(Runnable then) {
        if (WthihStore.takeIntro()) {
            WthihAnim.intro(chat.context(), then);
        } else {
            then.run();
        }
    }

    /** Puts the finished analysis into the sheet; a fresh one first assembles its evidence board. */
    private void reveal(JSONObject report, boolean fromCache) {
        openSheet().showReport(report, fromCache);
        JSONObject result = report.optJSONObject("report");
        if (!fromCache && !destroyed && WthihStore.animations() && result != null && result.has("card")) {
            AndroidUtilities.hideKeyboard(sheet.sheet.getCurrentFocus());
            WthihAnim.board(chat.context(), result, report.optInt("count"));
        }
    }

    /** Used without a floating button, from the chat list. */
    public void showActions() {
        showMenu();
    }

    private void busy(boolean value) {
        if (button != null) {
            button.setBusy(value);
        }
    }

    public void destroy() {
        destroyed = true;
        WthihEngine.Job job = WthihEngine.running(chatKey());
        if (job != null) {
            job.cancel();
        }
    }

    /** True when the start of a range has been picked in the message menu. */
    public boolean hasRangeStart() {
        return fromId != 0;
    }

    public void setRangeStart(int messageId) {
        fromId = messageId;
        Toast.makeText(chat.context(), "Начало отмечено. Открой меню последнего сообщения и выбери «Разобрать до сюда».", Toast.LENGTH_LONG).show();
    }

    public void setRangeEnd(int messageId) {
        WthihRange range = WthihRange.between(fromId, messageId);
        fromId = 0;
        start(range, false);
    }

    private void showShare(JSONObject saved) {
        Context context = chat.context();
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(22), 0, AndroidUtilities.dp(22), 0);
        CheckBox hide = checkBox(context, "Скрыть имена", false);
        layout.addView(hide);
        AlertDialog.Builder builder = new AlertDialog.Builder(context, chat.resources());
        builder.setTitle("Поделиться");
        builder.setView(layout);
        final AlertDialog[] dialog = new AlertDialog[1];
        String[] titles = {"Доска улик", "Медкарта чата", "Текстом"};
        for (int i = 0; i < titles.length; i++) {
            final int kind = i;
            TextView item = new TextView(context);
            item.setText(titles[i]);
            item.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            item.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, chat.resources()));
            item.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(13), 0, AndroidUtilities.dp(13));
            item.setBackground(Theme.getSelectorDrawable(Theme.getColor(Theme.key_listSelector, chat.resources()), false));
            item.setOnClickListener(v -> {
                dialog[0].dismiss();
                share(saved, kind, hide.isChecked());
            });
            layout.addView(item);
        }
        builder.setNegativeButton("Отмена", null);
        dialog[0] = builder.create();
        dialog[0].show();
    }

    private void share(JSONObject saved, int kind, boolean hideNames) {
        try {
            JSONObject report = saved.getJSONObject("report");
            String patient = chat.title();
            JSONArray people = saved.optJSONArray("people");
            if (hideNames) {
                if (people == null) {
                    Toast.makeText(chat.context(), "Этот разбор старый: чтобы скрыть имена, разбери заново", Toast.LENGTH_LONG).show();
                    return;
                }
                List<String> names = new ArrayList<>();
                for (int i = 0; i < people.length(); i++) {
                    names.add(people.getString(i));
                }
                report = WthihCore.hideNames(report, names);
                patient = "Чат без имени";
            }
            String caption = "What the hell is here?\n\n" + report.optString("summary");
            String awards = WthihCore.awards(report);
            if (!awards.isEmpty() && kind == 2) {
                caption += "\n\n" + awards;
            }
            if (kind == 2) {
                chat.share(caption);
                return;
            }
            if (!report.has("card")) {
                Toast.makeText(chat.context(), "Для картинки нажми «Разобрать заново»", Toast.LENGTH_LONG).show();
                return;
            }
            Bitmap bitmap = kind == 0
                    ? WthihCard.board(report, saved.optInt("count"))
                    : WthihCard.medical(report, patient, saved.optInt("count"));
            preview(bitmap, caption);
        } catch (Exception e) {
            FileLog.e(e);
            Toast.makeText(chat.context(), "Не получилось сделать картинку", Toast.LENGTH_SHORT).show();
        }
    }

    private void preview(Bitmap bitmap, String caption) {
        ImageView image = new ImageView(chat.context());
        image.setAdjustViewBounds(true);
        image.setMaxHeight((int) (AndroidUtilities.displaySize.y * 0.55f));
        image.setImageBitmap(bitmap);
        AlertDialog.Builder builder = new AlertDialog.Builder(chat.context(), chat.resources());
        builder.setTitle("Проверь перед отправкой");
        builder.setView(image);
        builder.setPositiveButton("Отправить", (d, w) -> {
            File file = WthihShare.save(bitmap);
            if (file != null) {
                chat.sendImage(file.getAbsolutePath(), caption);
            }
        });
        builder.setNegativeButton("Отмена", null);
        builder.show();
    }

    private String chatKey() {
        return WthihEngine.chatKey(chat.account(), chat.dialogId(), chat.topicId());
    }

    private JSONObject waitingReport;
    private boolean waitingFromCache;

    private void onTap() {
        intro(this::tapped);
    }

    private void tapped() {
        if (button.isReady() && waitingReport != null) {
            busy(false);
            reveal(waitingReport, waitingFromCache);
            waitingReport = null;
            return;
        }
        WthihEngine.Job job = WthihEngine.running(chatKey());
        if (job != null) {
            openSheet().showProgress(job.status);
            job.listener = listener(null);
        } else if (readMaxId > 0) {
            start(WthihRange.unread(readMaxId), false);
        } else {
            menu();
        }
    }

    private interface OnItem {
        void pick(int index);
    }

    private interface OnDay {
        void pick(Calendar day);
    }

    private void dialog(String title, CharSequence[] items, OnItem onItem) {
        AlertDialog.Builder builder = new AlertDialog.Builder(chat.context(), chat.resources());
        builder.setTitle(title);
        builder.setItems(items, (d, which) -> onItem.pick(which));
        builder.show();
    }

    private void showMenu() {
        intro(this::menu);
    }

    private void menu() {
        CharSequence[] items = {"Непрочитанные", "Последние 100", "Последние 500", "За сегодня", "Выбрать даты…", "Сохранённые разборы", "Настройки"};
        dialog("Что разобрать?", items, which -> {
            if (which == 0) {
                if (readMaxId > 0) {
                    start(WthihRange.unread(readMaxId), false);
                } else {
                    Toast.makeText(chat.context(), "Непрочитанных не было", Toast.LENGTH_SHORT).show();
                }
            } else if (which == 1) {
                start(WthihRange.last(100), false);
            } else if (which == 2) {
                start(WthihRange.last(500), false);
            } else if (which == 3) {
                Calendar today = Calendar.getInstance();
                start(WthihRange.dates(startOfDay(today), 0, "За сегодня"), false);
            } else if (which == 4) {
                pickDates();
            } else if (which == 5) {
                showSaved();
            } else {
                showSettings(null);
            }
        });
    }

    private static int startOfDay(Calendar day) {
        Calendar c = (Calendar) day.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return (int) (c.getTimeInMillis() / 1000);
    }

    private void pickDate(String title, OnDay picked) {
        Calendar now = Calendar.getInstance();
        DatePickerDialog dialog = new DatePickerDialog(chat.context(), (view, year, month, day) -> {
            Calendar c = Calendar.getInstance();
            c.set(year, month, day);
            picked.pick(c);
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.setTitle(title);
        dialog.show();
    }

    private void pickDates() {
        pickDate("С какого дня", from -> pickDate("По какой день", to -> {
            Calendar a = from.after(to) ? to : from;
            Calendar b = from.after(to) ? from : to;
            Calendar end = (Calendar) b.clone();
            end.add(Calendar.DAY_OF_MONTH, 1);
            String label = android.text.format.DateFormat.format("dd.MM", a) + " – " + android.text.format.DateFormat.format("dd.MM", b);
            start(WthihRange.dates(startOfDay(a), startOfDay(end), label), false);
        }));
    }

    private void showSaved() {
        List<JSONObject> reports = WthihStore.reports(chatKey());
        if (reports.isEmpty()) {
            Toast.makeText(chat.context(), "Сохранённых разборов нет", Toast.LENGTH_SHORT).show();
            return;
        }
        List<CharSequence> items = new ArrayList<>();
        for (JSONObject report : reports) {
            items.add(report.optString("label") + " · " + report.optInt("count") + " · "
                    + LocaleController.formatDateTime(report.optLong("created") / 1000, false));
        }
        dialog("Сохранённые разборы", items.toArray(new CharSequence[0]), which -> {
            JSONObject report = reports.get(which);
            WthihSheet target = openSheet();
            target.showReport(report, true);
            WthihEngine.checkOutdated(chat.account(), chat.dialogId(), chat.topicId(), report, target::markOutdated);
        });
    }

    private void showSettings(Runnable then) {
        Context context = chat.context();
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(22), 0, AndroidUtilities.dp(22), 0);
        TextView info = new TextView(context);
        info.setText("Ключ хранится только на этом телефоне. Для разбора тексты сообщений и голосовые отправляются в Google Gemini; "
                + "на бесплатном тарифе Google может использовать их для улучшения своих моделей, и их могут видеть проверяющие.");
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        info.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, chat.resources()));
        layout.addView(info);
        EditText key = field(context, "Ключ API Gemini", WthihStore.apiKey());
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(key);
        EditText model = field(context, WthihStore.DEFAULT_MODEL, WthihStore.model());
        layout.addView(model);
        CheckBox voices = checkBox(context, "Расшифровывать голосовые", WthihStore.voices());
        layout.addView(voices);
        CheckBox bold = checkBox(context, "Дерзкий тон", WthihStore.bold());
        layout.addView(bold);
        CheckBox swearing = checkBox(context, "С матом", WthihStore.swearing());
        layout.addView(swearing);
        CheckBox animations = checkBox(context, "Анимации (перо и доска)", WthihStore.animations());
        layout.addView(animations);
        CheckBox introAlways = checkBox(context, "Заставка при каждом открытии", WthihStore.introAlways());
        layout.addView(introAlways);
        AlertDialog.Builder builder = new AlertDialog.Builder(context, chat.resources());
        builder.setTitle("What the hell is here?");
        builder.setView(layout);
        builder.setPositiveButton("Сохранить", (d, w) -> {
            WthihStore.prefs().edit()
                    .putString("key", key.getText().toString().trim())
                    .putString("model", model.getText().toString().trim())
                    .putBoolean("voices", voices.isChecked())
                    .putBoolean("bold", bold.isChecked())
                    .putBoolean("swearing", swearing.isChecked())
                    .putBoolean("animations", animations.isChecked())
                    .putBoolean("intro_always", introAlways.isChecked())
                    .apply();
            if (then != null && !WthihStore.apiKey().isEmpty()) {
                then.run();
            }
        });
        builder.setNegativeButton("Отмена", null);
        builder.setNeutralButton("Стереть разборы", (d, w) -> {
            WthihStore.clearAll();
            Toast.makeText(context, "Все разборы удалены", Toast.LENGTH_SHORT).show();
        });
        builder.show();
    }

    private CheckBox checkBox(Context context, String text, boolean checked) {
        CheckBox box = new CheckBox(context);
        box.setText(text);
        box.setChecked(checked);
        box.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, chat.resources()));
        return box;
    }

    private EditText field(Context context, String hint, String value) {
        EditText field = new EditText(context);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(true);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, chat.resources()));
        field.setHintTextColor(Theme.getColor(Theme.key_dialogTextGray3, chat.resources()));
        return field;
    }

    private WthihRange lastRange;

    private void start(WthihRange range, boolean force) {
        if (WthihStore.apiKey().isEmpty()) {
            showSettings(() -> start(range, force));
            return;
        }
        WthihEngine.Job job = WthihEngine.running(chatKey());
        if (job != null) {
            Toast.makeText(chat.context(), "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
            openSheet().showProgress(job.status);
            job.listener = listener(null);
            return;
        }
        lastRange = range;
        openSheet().showProgress("Загружаю сообщения…");
        busy(true);
        WthihEngine.start(chat.account(), chat.dialogId(), chat.topicId(), range, force, listener(range));
    }

    private WthihEngine.Listener listener(WthihRange range) {
        return new WthihEngine.Listener() {
            @Override
            public void onStatus(String status) {
                if (sheet != null) {
                    sheet.setStatus(status);
                }
            }

            @Override
            public void onConfirm(int messages, int requests, Runnable proceed, Runnable stop) {
                if (destroyed) {
                    stop.run();
                    return;
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(chat.context(), chat.resources());
                builder.setTitle("Большой разбор");
                builder.setMessage("Сообщений: " + messages + ". Понадобится запросов к Gemini: " + requests + ".");
                builder.setPositiveButton("Разобрать", (d, w) -> proceed.run());
                builder.setNegativeButton("Отмена", (d, w) -> {
                    stop.run();
                    busy(false);
                    if (sheet != null) {
                        sheet.sheet.dismiss();
                    }
                });
                AlertDialog dialog = builder.create();
                dialog.setCancelable(false);
                dialog.setCanceledOnTouchOutside(false);
                dialog.show();
            }

            @Override
            public void onReport(JSONObject report, boolean fromCache) {
                if (button == null || sheet != null && sheet.sheet.isShowing()) {
                    busy(false);
                    reveal(report, fromCache);
                } else {
                    // The sheet was closed while waiting: do not pop up over the chat.
                    waitingReport = report;
                    waitingFromCache = fromCache;
                    button.setReady();
                }
            }

            @Override
            public void onError(String message) {
                busy(false);
                if (sheet == null || !sheet.sheet.isShowing()) {
                    openSheet();
                }
                sheet.showError(message);
            }
        };
    }

    private WthihSheet openSheet() {
        if (sheet != null && sheet.sheet.isShowing()) {
            return sheet;
        }
        final WthihSheet[] created = new WthihSheet[1];
        created[0] = new WthihSheet(chat.context(), chat.resources(), new WthihSheet.Actions() {
            @Override
            public void openMessage(int id) {
                created[0].sheet.dismiss();
                chat.scrollTo(id);
            }

            @Override
            public void cancel() {
                WthihEngine.Job job = WthihEngine.running(chatKey());
                if (job != null) {
                    job.cancel();
                }
                busy(false);
            }

            @Override
            public void refresh(boolean force) {
                JSONObject report = created[0].current;
                WthihRange range = lastRange;
                JSONArray ids = report == null ? null : report.optJSONArray("range");
                if (ids != null) {
                    range = WthihRange.between(ids.optInt(0), ids.optInt(1));
                    range.label = report.optString("label");
                }
                if (range != null) {
                    start(range, force);
                }
            }

            @Override
            public void share(JSONObject report) {
                created[0].sheet.dismiss();
                showShare(report);
            }

            @Override
            public List<JSONObject> saved() {
                return WthihStore.reports(chatKey());
            }

            @Override
            public void delete(JSONObject report) {
                WthihStore.deleteReport(chatKey(), report.optString("key"));
            }

            @Override
            public void ask(JSONObject report, String question, WthihEngine.Answer callback) {
                WthihEngine.ask(chat.account(), chat.dialogId(), chat.topicId(), report, question, callback);
            }
        });
        sheet = created[0];
        sheet.sheet.show();
        return sheet;
    }
}
