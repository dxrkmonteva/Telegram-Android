package org.telegram.ui.Wthih;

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
import org.telegram.ui.ActionBar.BottomSheet;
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
        /** How many messages were unread when the chat was opened. */
        int unread();
        /** Bottom edge, in the content view's coordinates, that the button must stay above. */
        int bottomLimit();
        int topLimit();
        boolean hidden();
        void openChat(long dialogId);
        /** Puts the text into the input field as a reply; nothing is sent. */
        void reply(int messageId, String text);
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
        this.extras = new WthihExtras(this, chat);
    }

    private final WthihExtras extras;

    boolean destroyed() {
        return destroyed;
    }

    /** What the message menu calls the joke lie detector. */
    public String lieTitle() {
        return WthihStore.swearing() ? "Детектор пиздежа" : "Детектор лжи";
    }

    public void suggestReply(int messageId) {
        intro(() -> extras.replies(messageId));
    }

    public void checkLie(int messageId) {
        intro(() -> extras.lie(messageId));
    }

    void goBack(Runnable back) {
        if (!destroyed) {
            back.run();
        }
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

    void busy(boolean value) {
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

    private Bitmap picture(JSONObject report, JSONObject saved, int kind, boolean hidden) {
        return kind == 0 ? WthihCard.board(report, saved.optInt("count"))
                : WthihCard.medical(report, hidden ? "Чат без имени" : chat.title(), saved.optInt("count"));
    }

    /** The report, with names replaced if asked; null when an old report has no list of people. */
    private JSONObject shared(JSONObject saved, boolean hideNames) throws org.json.JSONException {
        JSONObject report = saved.getJSONObject("report");
        if (!hideNames) {
            return report;
        }
        JSONArray people = saved.optJSONArray("people");
        if (people == null) {
            Toast.makeText(chat.context(), "Этот разбор старый: чтобы скрыть имена, разбери заново", Toast.LENGTH_LONG).show();
            return null;
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < people.length(); i++) {
            names.add(people.getString(i));
        }
        return WthihCore.hideNames(report, names);
    }

    private void showShare(JSONObject saved, Runnable back) {
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = WthihPaper.sheet(context, chat.resources(), layout);
        boolean[] leaving = returnTo(target, back);
        WthihPaper.text(layout, "Поделиться", 22, WthihPaper.INK, WthihPaper.stamp()).setGravity(android.view.Gravity.CENTER);
        LinearLayout row = new LinearLayout(context);
        row.setPadding(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8), 0);
        layout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        CheckBox hide = checkBox(context, "Скрыть имена", false);
        hide.setTextColor(WthihPaper.INK);

        JSONObject original = saved.optJSONObject("report");
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            row.removeAllViews();
            if (original == null || !original.has("card")) {
                WthihPaper.text(layout, "Для картинок нажми «Разобрать заново»", 13, WthihPaper.SOFT, null);
                return;
            }
            try {
                JSONObject report = shared(saved, hide.isChecked());
                if (report == null) {
                    hide.setChecked(false);
                    return;
                }
                String[] names = {"Доска улик", "Медкарта чата"};
                for (int i = 0; i < 2; i++) {
                    Bitmap bitmap = picture(report, saved, i, hide.isChecked());
                    LinearLayout column = WthihPaper.column(context);
                    ImageView image = new ImageView(context);
                    image.setAdjustViewBounds(true);
                    image.setImageBitmap(bitmap);
                    image.setOnClickListener(v -> {
                        if (leaving[0]) {
                            return;
                        }
                        leaving[0] = true;
                        target.dismiss();
                        preview(bitmap, caption(report), () -> showShare(saved, back));
                    });
                    column.addView(image, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                    WthihPaper.text(column, names[i], 15, WthihPaper.INK, WthihPaper.marck()).setGravity(android.view.Gravity.CENTER);
                    row.addView(column, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 6, 6, 6, 0));
                }
            } catch (Exception e) {
                FileLog.e(e);
                Toast.makeText(context, "Не получилось сделать картинку", Toast.LENGTH_SHORT).show();
            }
        };
        hide.setOnClickListener(v -> render[0].run());
        layout.addView(hide, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 16, 4, 16, 4));
        WthihPaper.button(layout, "Отправить текстом", WthihPaper.BADGE, () -> {
            try {
                JSONObject report = shared(saved, hide.isChecked());
                if (report != null) {
                    leaving[0] = true;
                    target.dismiss();
                    String awards = WthihCore.awards(report);
                    chat.share(caption(report) + (awards.isEmpty() ? "" : "\n\n" + awards));
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
        render[0].run();
        target.show();
    }

    private static String caption(JSONObject report) {
        return "What the hell is here?\n\n" + report.optString("summary");
    }

    void preview(Bitmap bitmap, String caption, Runnable back) {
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
        // The button cancels the dialog too, so going back from the button as well would do it twice.
        builder.setNegativeButton("Отмена", null);
        builder.setOnCancelListener(d -> back.run());
        builder.show();
    }

    String chatKey() {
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

    /** Runs back once the window is closed, unless destroyed or the returned flag was set first. */
    boolean[] returnTo(BottomSheet window, Runnable back) {
        final boolean[] leaving = new boolean[1];
        window.setOnDismissListener((android.content.DialogInterface.OnDismissListener) d -> {
            if (!leaving[0] && !destroyed) {
                back.run();
            }
        });
        return leaving;
    }


    private void showMenu() {
        intro(this::menu);
    }

    private void menu() {
        WthihMenu.show(chat.context(), chat.resources(), readMaxId > 0 ? chat.unread() : 0, which -> {
            if (which == WthihMenu.UNREAD) {
                start(WthihRange.unread(readMaxId), false);
            } else if (which == WthihMenu.LAST_100) {
                start(WthihRange.last(100), false);
            } else if (which == WthihMenu.LAST_500) {
                start(WthihRange.last(500), false);
            } else if (which == WthihMenu.TODAY) {
                start(WthihRange.dates(startOfDay(Calendar.getInstance()), 0, "За сегодня"), false);
            } else if (which == WthihMenu.DATES) {
                pickDates();
            } else if (which == WthihMenu.DOSSIER) {
                extras.dossier(this::menu);
            } else if (which == WthihMenu.ARCHIVE) {
                extras.archive(this::menu);
            } else if (which == WthihMenu.ARCHIVE_STORE) {
                new WthihArchiveScreens(this, chat).home(this::menu);
            } else if (which == WthihMenu.PAIR) {
                extras.pair(this::menu);
            } else if (which == WthihMenu.BRIEF) {
                extras.brief(this::menu);
            } else if (which == WthihMenu.PREDICT) {
                extras.predictions(this::menu);
            } else if (which == WthihMenu.SAVED) {
                showSaved();
            } else if (which == WthihMenu.HALL) {
                showHall();
            } else if (which == WthihMenu.YEAR) {
                showYear();
            } else if (which == WthihMenu.VERDICT) {
                Toast.makeText(chat.context(), "В чате зажми первое сообщение спора → «Разобрать отсюда», потом последнее → «Кто прав? (досюда)»", Toast.LENGTH_LONG).show();
            } else {
                showSettings(null);
            }
        });
    }

    private void showHall() {
        LinearLayout layout = WthihPaper.column(chat.context());
        BottomSheet target = WthihPaper.sheet(chat.context(), chat.resources(), layout);
        WthihPaper.text(layout, "Зал славы", 26, WthihPaper.INK, WthihPaper.stamp()).setGravity(android.view.Gravity.CENTER);
        try {
            List<JSONObject> people = WthihCore.hall(WthihStore.reports(chatKey()));
            if (people.isEmpty()) {
                LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
                WthihPaper.text(page, "Пока пусто. Номинации появляются после новых разборов.", 20, WthihPaper.INK, WthihPaper.hand());
            }
            String[] medals = {"🥇", "🥈", "🥉"};
            for (int i = 0; i < people.size(); i++) {
                JSONObject person = people.get(i);
                LinearLayout page = WthihPaper.page(layout, WthihPaper.BADGE);
                WthihPaper.text(page, (i < medals.length ? medals[i] : "🎖") + "  " + person.optString("name") + " · " + person.optInt("total"),
                        20, WthihPaper.GOLD, WthihPaper.marck());
                WthihPaper.text(page, person.optString("titles"), 18, WthihPaper.PAPER, WthihPaper.hand());
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        returnTo(target, this::menu);
        target.show();
    }

    /** The year's results from the saved analyses of this chat; January still looks back. */
    private void showYear() {
        Calendar now = Calendar.getInstance();
        int number = now.get(Calendar.YEAR) - (now.get(Calendar.MONTH) == Calendar.JANUARY ? 1 : 0);
        Calendar edge = Calendar.getInstance();
        edge.clear();
        edge.set(number, Calendar.JANUARY, 1);
        long from = edge.getTimeInMillis();
        edge.set(Calendar.YEAR, number + 1);
        LinearLayout layout = WthihPaper.column(chat.context());
        BottomSheet target = WthihPaper.sheet(chat.context(), chat.resources(), layout);
        boolean[] leaving = returnTo(target, this::menu);
        WthihPaper.text(layout, "Дело года " + number, 28, WthihPaper.INK, WthihPaper.stamp()).setGravity(android.view.Gravity.CENTER);
        try {
            JSONObject year = WthihCore.yearCase(WthihStore.reports(chatKey()), from, edge.getTimeInMillis());
            if (year == null) {
                LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
                WthihPaper.text(page, "Дело пустое: в этом чате за год нет ни одного разбора.", 20, WthihPaper.INK, WthihPaper.hand());
            } else {
                showYear(layout, year);
                WthihPaper.button(layout, "Отправить картинкой", WthihPaper.RED, () -> {
                    Bitmap bitmap = WthihCard.year(year, number, chat.title());
                    leaving[0] = true;
                    target.dismiss();
                    preview(bitmap, "🎄 Дело года " + number, this::showYear);
                });
                WthihPaper.button(layout, "Отправить текстом", WthihPaper.BADGE, () -> {
                    leaving[0] = true;
                    target.dismiss();
                    chat.share(WthihCore.yearText(year, number));
                });
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        target.show();
    }

    private void showYear(LinearLayout layout, JSONObject year) throws org.json.JSONException {
        LinearLayout summary = WthihPaper.page(layout, WthihPaper.PAPER);
        WthihPaper.text(summary, "Разборов: " + year.getInt("analyses") + "\nСообщений в деле: " + year.getInt("messages")
                + "\nСредний бардак: " + year.getInt("chaos") + "/10", 15, WthihPaper.INK, WthihPaper.mono());
        JSONArray people = year.getJSONArray("people");
        String[] medals = {"Главный обвиняемый", "Соучастник", "Проходил мимо"};
        for (int i = 0; i < people.length(); i++) {
            JSONObject person = people.getJSONObject(i);
            LinearLayout page = WthihPaper.page(layout, WthihPaper.BADGE);
            WthihPaper.text(page, medals[i], 14, WthihPaper.GOLD, WthihPaper.stamp());
            WthihPaper.text(page, person.getString("name") + " · " + person.getInt("total"), 22, WthihPaper.PAPER, WthihPaper.marck());
            WthihPaper.text(page, person.getString("titles"), 17, WthihPaper.PAPER, WthihPaper.hand());
        }
        JSONObject worst = year.getJSONObject("worst");
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        WthihPaper.text(page, "Худший день · " + LocaleController.formatDateTime(worst.optLong("created") / 1000, false)
                + " · " + worst.getJSONObject("report").optInt("chaos") + "/10", 15, WthihPaper.RED, WthihPaper.stamp());
        WthihPaper.text(page, worst.getJSONObject("report").optString("summary"), 20, WthihPaper.INK, WthihPaper.hand());
        String[][] lists = {{"diagnoses", "Диагнозы года"}, {"headlines", "Заголовки года"}};
        for (String[] list : lists) {
            JSONArray values = year.getJSONArray(list[0]);
            if (values.length() == 0) {
                continue;
            }
            LinearLayout sheetOfPaper = WthihPaper.page(layout, WthihPaper.PAPER);
            WthihPaper.text(sheetOfPaper, list[1], 17, WthihPaper.RED, WthihPaper.stamp());
            for (int i = 0; i < values.length(); i++) {
                WthihPaper.text(sheetOfPaper, "• " + values.getString(i), 19, WthihPaper.INK, WthihPaper.hand());
            }
        }
    }

    public void setRangeVerdict(int messageId) {
        WthihRange range = WthihRange.between(fromId, messageId);
        fromId = 0;
        intro(() -> judge(range));
    }

    private void judge(WthihRange range) {
        if (WthihStore.apiKey().isEmpty()) {
            showSettings(() -> judge(range));
            return;
        }
        Context context = chat.context();
        LinearLayout layout = WthihPaper.column(context);
        BottomSheet target = WthihPaper.sheet(context, chat.resources(), layout);
        final WthihEngine.Job[] job = new WthihEngine.Job[1];
        job[0] = WthihEngine.verdict(chat.account(), chat.dialogId(), chat.topicId(), range, new WthihEngine.Verdict() {
            @Override
            public void onVerdict(JSONObject verdict) {
                busy(false);
                if (!destroyed && target.isShowing()) {
                    showVerdict(layout, target, verdict);
                } else if (!destroyed) {
                    Toast.makeText(context, "Вердикт готов: выбери тот же отрывок ещё раз, это бесплатно", Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onError(String message) {
                busy(false);
                layout.removeAllViews();
                WthihPaper.text(layout, "Не получилось", 22, WthihPaper.RED, WthihPaper.stamp());
                WthihPaper.text(layout, message, 15, WthihPaper.INK, null);
            }
        });
        if (job[0] == null) {
            Toast.makeText(context, "Уже разбираю — дождись или отмени", Toast.LENGTH_SHORT).show();
            return;
        }
        busy(true);
        WthihPaper.text(layout, "Суд удаляется на совещание…", 22, WthihPaper.INK, WthihPaper.hand()).setGravity(android.view.Gravity.CENTER);
        if (WthihStore.animations()) {
            layout.addView(WthihAnim.quill(context, WthihPaper.INK), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 92));
        }
        WthihPaper.link(layout, "Отменить", () -> {
            job[0].cancel();
            busy(false);
            target.dismiss();
        });
        target.show();
    }

    private void showVerdict(LinearLayout layout, BottomSheet target, JSONObject verdict) {
        layout.removeAllViews();
        WthihPaper.text(layout, "Вердикт", 28, WthihPaper.INK, WthihPaper.stamp()).setGravity(android.view.Gravity.CENTER);
        WthihPaper.text(layout, verdict.optString("topic"), 22, WthihPaper.INK, WthihPaper.marck()).setGravity(android.view.Gravity.CENTER);
        JSONArray sides = verdict.optJSONArray("sides");
        for (int i = 0; sides != null && i < sides.length(); i++) {
            JSONObject side = sides.optJSONObject(i);
            LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
            WthihPaper.text(page, side.optString("name"), 21, WthihPaper.RED, WthihPaper.marck());
            WthihPaper.text(page, side.optString("position"), 15, WthihPaper.INK, null);
            JSONArray arguments = side.optJSONArray("arguments");
            for (int k = 0; arguments != null && k < arguments.length(); k++) {
                WthihPaper.text(page, "• " + arguments.optString(k), 14, WthihPaper.SOFT, null);
            }
        }
        TextView winner = WthihPaper.text(layout, WthihCore.winnerLine(verdict), 26, WthihPaper.RED, WthihPaper.stamp());
        winner.setGravity(android.view.Gravity.CENTER);
        winner.setRotation(-4);
        winner.setScaleX(2.2f);
        winner.setScaleY(2.2f);
        winner.setAlpha(0);
        winner.animate().scaleX(1).scaleY(1).alpha(1).setStartDelay(300).setDuration(220)
                .withEndAction(() -> winner.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)).start();
        LinearLayout page = WthihPaper.page(layout, WthihPaper.PAPER);
        WthihPaper.text(page, verdict.optString("verdict"), 21, WthihPaper.INK, WthihPaper.hand());
        JSONArray evidence = verdict.optJSONArray("evidence");
        for (int i = 0; evidence != null && i < evidence.length(); i++) {
            JSONObject item = evidence.optJSONObject(i);
            TextView view = WthihPaper.text(layout, "Улика " + (i + 1) + " · " + item.optString("who") + "\n" + item.optString("text"), 13, WthihPaper.INK, null);
            ((LinearLayout.LayoutParams) view.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(3), AndroidUtilities.dp(12), AndroidUtilities.dp(3));
            view.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(7), AndroidUtilities.dp(10), AndroidUtilities.dp(7));
            WthihPaper.clickable(view, 0xffefe2c6, 6, () -> {
                target.dismiss();
                chat.scrollTo(item.optInt("id"));
            });
        }
        WthihPaper.button(layout, "Отправить текстом", WthihPaper.RED, () -> {
            target.dismiss();
            chat.share(WthihCore.verdictText(verdict));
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

    private void pickDates() {
        extras.calendar(this::menu, (from, to) -> {
            Calendar end = (Calendar) to.clone();
            end.add(Calendar.DAY_OF_MONTH, 1);
            String label = android.text.format.DateFormat.format("dd.MM", from) + " – " + android.text.format.DateFormat.format("dd.MM", to);
            start(WthihRange.dates(startOfDay(from), startOfDay(end), label), false);
        });
    }

    private void showSaved() {
        List<JSONObject> reports = WthihStore.reports(chatKey());
        if (reports.isEmpty()) {
            Toast.makeText(chat.context(), "Сохранённых разборов нет", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout layout = WthihPaper.column(chat.context());
        BottomSheet target = WthihPaper.sheet(chat.context(), chat.resources(), layout);
        WthihPaper.text(layout, "Сохранённые разборы", 22, WthihPaper.INK, WthihPaper.stamp()).setGravity(android.view.Gravity.CENTER);
        boolean[] leaving = returnTo(target, this::menu);
        for (JSONObject report : reports) {
            TextView row = WthihPaper.text(layout, report.optString("label") + " · " + report.optInt("count") + "\n"
                    + LocaleController.formatDateTime(report.optLong("created") / 1000, false), 15, WthihPaper.INK, WthihPaper.mono());
            row.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
            ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
            WthihPaper.clickable(row, WthihPaper.PAPER, 8, () -> {
                leaving[0] = true;
                target.dismiss();
                open(report, this::showSaved);
            });
        }
        target.show();
    }

    private void open(JSONObject report, Runnable back) {
        WthihSheet target = openSheet();
        target.back = back;
        target.showReport(report, true);
        WthihEngine.checkOutdated(chat.account(), chat.dialogId(), chat.topicId(), report, target::markOutdated);
    }

    void showSettings(Runnable then) {
        Context context = chat.context();
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(22), 0, AndroidUtilities.dp(22), 0);
        TextView info = new TextView(context);
        info.setText("Ключ хранится только на этом телефоне. Для разбора тексты сообщений и голосовые отправляются в Google Gemini; "
                + "на бесплатном тарифе Google может использовать их для улучшения своих моделей, и их могут видеть проверяющие.");
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        info.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, chat.resources()));
        info.append("\n\nЗапросов сегодня: " + WthihStore.requestsToday());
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
        CheckBox detailed = checkBox(context, "Всегда подробно", WthihStore.detailed());
        layout.addView(detailed);
        CheckBox animations = checkBox(context, "Анимации (перо и доска)", WthihStore.animations());
        layout.addView(animations);
        CheckBox introAlways = checkBox(context, "Заставка при каждом открытии", WthihStore.introAlways());
        layout.addView(introAlways);
        CheckBox winter = checkBox(context, "Зима ❄️ (иней и снег)", WthihStore.winter());
        layout.addView(winter);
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
                    .putBoolean("detailed", detailed.isChecked())
                    .putBoolean("animations", animations.isChecked())
                    .putBoolean("intro_always", introAlways.isChecked())
                    .putBoolean("winter", winter.isChecked())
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
        if (then == null) {
            // Opened from the menu: saving, cancelling and going back all return to it.
            builder.setOnDismissListener(d -> {
                if (!destroyed) {
                    menu();
                }
            });
        }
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
                created[0].back = null;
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
                Runnable back = created[0].back;
                created[0].back = null;
                created[0].sheet.dismiss();
                showShare(report, () -> open(report, back));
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
            public void ask(JSONObject report, String question, boolean detailed, WthihEngine.Answer callback) {
                WthihEngine.ask(chat.account(), chat.dialogId(), chat.topicId(), report, question, detailed, callback);
            }
        });
        sheet = created[0];
        returnTo(sheet.sheet, () -> {
            if (created[0].back != null) {
                created[0].back.run();
            }
        });
        sheet.sheet.show();
        return sheet;
    }
}
