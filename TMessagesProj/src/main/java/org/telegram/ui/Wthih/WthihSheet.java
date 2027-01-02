package org.telegram.ui.Wthih;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** The case file: progress, the analysis itself and the interrogation about it. */
class WthihSheet {

    interface Actions {
        void openMessage(int id);
        void cancel();
        void refresh(boolean force);
        void delete(JSONObject report);
        void share(JSONObject report);
        /** All saved analyses of this chat. */
        java.util.List<JSONObject> saved();
        void ask(JSONObject report, String question, boolean detailed, WthihEngine.Answer callback);
    }

    final BottomSheet sheet;
    private final Context context;
    private final Actions actions;
    private final LinearLayout content;
    private TextView status;
    /** The report on screen. */
    JSONObject current;
    /** Where to return when the sheet is closed; null means back to the chat. */
    Runnable back;

    WthihSheet(Context context, Theme.ResourcesProvider resourcesProvider, Actions actions) {
        this.context = context;
        this.actions = actions;
        content = WthihPaper.column(context);
        sheet = WthihPaper.sheet(context, resourcesProvider, content);
    }

    private static final String TITLE = "What the hell is here?";
    private static final String[] WAITING = {
            "Читаю этот бардак…", "Выясняю, кто это начал…", "Отделяю дело от болтовни…",
            "Ищу, договорились ли хоть о чём-то…", "Делаю умное лицо…"
    };
    private static final String[] WAITING_SWEARING = {
            "Читаю этот пиздец…", "Выясняю, кто, блин, это начал…", "Отделяю дело от трёпа…",
            "Ищу, договорились ли хоть о чём-то, мать их…"
    };
    private static final String[] QUESTIONS = {"Кто это начал?", "Что в итоге решили?", "Кто слился?", "Что от меня хотят?"};

    private View frost;

    private void thaw() {
        if (frost != null) {
            ((ViewGroup) frost.getParent()).removeView(frost);
            frost = null;
        }
    }

    /** Ice over a fresh analysis; it lies under the closing cross. */
    private void freeze(boolean fromCache) {
        thaw();
        if (fromCache || !WthihStore.winter()) {
            return;
        }
        ViewGroup frame = (ViewGroup) content.getParent().getParent();
        frost = new WthihWinterViews.Frost(context);
        frame.addView(frost, frame.getChildCount() - 1,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    private void title() {
        TextView title = WthihPaper.text(content, TITLE, 30, WthihPaper.INK, WthihPaper.gothic());
        title.setGravity(Gravity.CENTER);
    }

    void showProgress(String value) {
        content.removeAllViews();
        thaw();
        if (WthihStore.animations()) {
            content.addView(WthihAnim.quill(context, WthihPaper.INK), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 92));
        } else {
            title();
        }
        LinearLayout page = WthihPaper.page(content, WthihPaper.PAPER);
        status = WthihPaper.text(page, value, 14, WthihPaper.SOFT, WthihPaper.mono());
        if (!WthihStore.style().isEmpty()) {
            waiting(WthihPaper.text(page, "", 22, WthihPaper.INK, WthihPaper.hand()), 0);
        }
        WthihPaper.link(content, "Отменить", () -> {
            actions.cancel();
            sheet.dismiss();
        });
    }

    /** Changes the waiting line while it stays on screen. */
    private void waiting(TextView view, int step) {
        String[] lines = WthihStore.swearing() ? WAITING_SWEARING : WAITING;
        view.setText(lines[step % lines.length]);
        view.postDelayed(() -> {
            if (view.getParent() != null) {
                waiting(view, step + 1);
            }
        }, 2500);
    }

    void setStatus(String value) {
        if (status != null) {
            status.setText(value);
        }
    }

    void showError(String message) {
        content.removeAllViews();
        thaw();
        status = null;
        title();
        LinearLayout page = WthihPaper.page(content, WthihPaper.PAPER);
        WthihPaper.text(page, "Не получилось", 20, WthihPaper.RED, WthihPaper.stamp());
        WthihPaper.text(page, message, 15, WthihPaper.INK, null);
        WthihPaper.button(content, "Закрыть", WthihPaper.BADGE, sheet::dismiss);
    }

    private TextView outdated;

    void markOutdated() {
        if (outdated != null) {
            outdated.setVisibility(View.VISIBLE);
        }
    }

    void showReport(JSONObject saved, boolean fromCache) {
        current = saved;
        content.removeAllViews();
        status = null;
        JSONObject report = saved.optJSONObject("report");
        JSONObject local = saved.optJSONObject("local");
        if (report == null) {
            showError("Сохранённый разбор повреждён.");
            return;
        }
        freeze(fromCache);
        title();
        String info = saved.optString("label") + " · сообщений: " + saved.optInt("count")
                + (fromCache ? "\nсохранённый разбор от " + LocaleController.formatDateTime(saved.optLong("created") / 1000, false) : "");
        WthihPaper.text(content, info, 12, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
        outdated = WthihPaper.button(content, "Переписка изменилась — обновить", WthihPaper.BADGE, () -> actions.refresh(false));
        outdated.setVisibility(View.GONE);
        if (saved.optBoolean("truncated")) {
            WthihPaper.text(content, "Диапазон слишком большой: взяты последние " + saved.optInt("count") + " сообщений.", 13, WthihPaper.RED, null);
        }

        if (report.has("chaos")) {
            content.addView(WthihAnim.gauge(context, report.optInt("chaos"), WthihStore.swearing()),
                    LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 0));
        }
        int[] levels = WthihCore.history(actions.saved(), saved);
        if (levels.length > 1) {
            int before = levels[levels.length - 2], now = levels[levels.length - 1];
            WthihPaper.text(content, "В прошлый раз было " + before + "/10, сейчас " + now + "/10"
                    + (now > before ? " — бардак растёт" : now < before ? " — стало спокойнее" : " — стабильно"),
                    12, WthihPaper.SOFT, WthihPaper.mono()).setGravity(Gravity.CENTER);
            content.addView(WthihAnim.history(context, levels, WthihPaper.SOFT), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 64));
        }

        LinearLayout page = WthihPaper.page(content, WthihPaper.PAPER);
        WthihPaper.text(page, report.optString("summary"), 22, WthihPaper.INK, WthihPaper.hand()).setTextIsSelectable(true);
        if (!report.optString("note").isEmpty()) {
            WthihPaper.text(page, "⚠ " + report.optString("note"), 13, WthihPaper.SOFT, null);
        }

        // The long retelling is a separate request, made only when asked for.
        if (!WthihStore.detailed()) {
            LinearLayout more = WthihPaper.column(context);
            TextView[] link = new TextView[1];
            final boolean[] asking = new boolean[1];
            link[0] = WthihPaper.link(content, "📖 Подробнее", () -> {
                if (asking[0]) {
                    return;
                }
                asking[0] = true;
                link[0].setText("Расписываю подробно…");
                actions.ask(saved, "Перескажи всю переписку подробно и по порядку.", true, (value, ok, evidence) -> {
                    asking[0] = false;
                    if (!ok) {
                        link[0].setText("📖 Подробнее");
                        Toast.makeText(context, value, Toast.LENGTH_LONG).show();
                        return;
                    }
                    link[0].setVisibility(View.GONE);
                    more.removeAllViews();
                    LinearLayout retelling = WthihPaper.page(more, WthihPaper.PAPER);
                    WthihPaper.text(retelling, value, 16, WthihPaper.INK, null).setTextIsSelectable(true);
                    evidence(more, evidence);
                });
            });
            content.addView(more, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        String awards = WthihCore.awards(report);
        if (!awards.isEmpty()) {
            LinearLayout badge = WthihPaper.page(content, WthihPaper.BADGE);
            WthihPaper.text(badge, "Номинации", 16, WthihPaper.GOLD, WthihPaper.stamp());
            WthihPaper.text(badge, awards, 19, WthihPaper.PAPER, WthihPaper.hand());
        }

        WthihPaper.button(content, "Поделиться", WthihPaper.RED, () -> actions.share(saved));
        if (report.has("card")) {
            WthihPaper.link(content, "🧷 Открыть доску улик",
                    () -> WthihAnim.board(context, report, saved.optInt("count")));
        }

        JSONObject sources = saved.optJSONObject("sources");
        for (String[] section : WthihCore.SECTIONS) {
            boolean open = "important".equals(section[0]) || "for_me".equals(section[0])
                    || "decisions".equals(section[0]) || "tasks".equals(section[0]);
            section(section[1], report.optJSONArray(section[0]), sources, open);
        }
        if (local != null) {
            section("Ещё без твоего ответа", local.optJSONArray("unanswered"), sources, true);
            section("Ссылки", local.optJSONArray("links"), sources, false);
            section("Файлы", local.optJSONArray("files"), sources, false);
        }

        interrogation(saved);

        WthihPaper.link(content, "Разобрать заново (потратит запросы)", () -> actions.refresh(true));
        WthihPaper.link(content, "Удалить этот разбор", () -> {
            actions.delete(saved);
            sheet.dismiss();
        });
    }

    private void interrogation(JSONObject saved) {
        WthihPaper.tab(content, "Допрос", WthihPaper.RED, () -> {
        });
        LinearLayout page = WthihPaper.page(content, WthihPaper.PAPER);
        ((LinearLayout.LayoutParams) page.getLayoutParams()).topMargin = 0;

        LinearLayout chips = new LinearLayout(context);
        chips.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(14), 0);
        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        page.addView(chipScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        EditText input = new EditText(context);
        input.setHint("Спроси детектива…");
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(WthihPaper.INK);
        input.setHintTextColor(WthihPaper.SOFT);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        page.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 0));
        TextView ask = WthihPaper.button(page, "Допросить", WthihPaper.BADGE, () -> {
        });
        LinearLayout answers = WthihPaper.column(context);
        page.addView(answers, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final boolean[] asking = new boolean[1];
        Runnable send = () -> {
            String question = input.getText().toString().trim();
            if (question.isEmpty() || asking[0]) {
                return;
            }
            asking[0] = true;
            AndroidUtilities.hideKeyboard(input);
            LinearLayout block = WthihPaper.column(context);
            answers.addView(block, 0, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 4));
            WthihPaper.text(block, "— " + question, 13, WthihPaper.RED, WthihPaper.mono());
            TextView answer = WthihPaper.text(block, "Листаю дело…", 15, WthihPaper.INK, WthihPaper.mono());
            actions.ask(saved, question, WthihStore.detailed(), (value, ok, evidence) -> {
                asking[0] = false;
                if (ok) {
                    input.setText("");
                    type(answer, value, () -> {
                        evidence(block, evidence);
                        if (!WthihStore.detailed()) {
                            moreLink(saved, question, block, asking);
                        }
                    });
                } else {
                    answer.setText(value);
                }
            });
        };
        ask.setOnClickListener(v -> send.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            send.run();
            return true;
        });
        for (String question : QUESTIONS) {
            TextView chip = new TextView(context);
            chip.setText(question);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            chip.setTextColor(WthihPaper.INK);
            chip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(7), AndroidUtilities.dp(11), AndroidUtilities.dp(7));
            WthihPaper.clickable(chip, 0xffefe2c6, 16, () -> {
                input.setText(question);
                send.run();
            });
            chips.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 4, 2, 4, 2));
        }
    }

    /** Under a short answer: the same question again, answered at length in its place. */
    private void moreLink(JSONObject saved, String question, LinearLayout block, boolean[] asking) {
        TextView[] link = new TextView[1];
        link[0] = WthihPaper.link(block, "📖 Подробнее", () -> {
            if (asking[0]) {
                return;
            }
            asking[0] = true;
            link[0].setText("Расписываю подробно…");
            actions.ask(saved, question, true, (value, ok, evidence) -> {
                asking[0] = false;
                if (!ok) {
                    link[0].setText("📖 Подробнее");
                    Toast.makeText(context, value, Toast.LENGTH_LONG).show();
                    return;
                }
                block.removeAllViews();
                WthihPaper.text(block, "— " + question, 13, WthihPaper.RED, WthihPaper.mono());
                WthihPaper.text(block, value, 15, WthihPaper.INK, WthihPaper.mono()).setTextIsSelectable(true);
                evidence(block, evidence);
            });
        });
    }

    /** Prints an answer the way a typewriter would; a tap prints the rest at once. */
    private static void type(TextView view, String value, Runnable done) {
        if (!WthihStore.animations()) {
            view.setText(value);
            view.setTextIsSelectable(true);
            done.run();
            return;
        }
        final int[] shown = {0};
        final boolean[] finished = {false};
        final int step = Math.max(1, value.length() / 220);
        Runnable finish = () -> {
            if (!finished[0]) {
                finished[0] = true;
                view.setText(value);
                view.setOnClickListener(null);
                view.setTextIsSelectable(true);
                done.run();
            }
        };
        view.setOnClickListener(v -> finish.run());
        new Runnable() {
            @Override
            public void run() {
                if (finished[0]) {
                    return;
                }
                shown[0] += step;
                if (shown[0] >= value.length() || !view.isAttachedToWindow()) {
                    finish.run();
                    return;
                }
                view.setText(value.substring(0, shown[0]) + "▌");
                if (shown[0] % (step * 3) < step) {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                char last = value.charAt(shown[0] - 1);
                view.postDelayed(this, last == '.' || last == '!' || last == '?' ? 220 : 28);
            }
        }.run();
    }

    /** The quoted messages an answer stands on; a tap opens the message. */
    private void evidence(LinearLayout parent, JSONArray evidence) {
        for (int i = 0; evidence != null && i < evidence.length(); i++) {
            JSONObject item = evidence.optJSONObject(i);
            if (item == null) {
                continue;
            }
            int id = item.optInt("id");
            TextView view = WthihPaper.text(parent, "Улика " + (i + 1) + " · " + item.optString("who") + "\n" + item.optString("text"),
                    13, WthihPaper.INK, null);
            view.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(7), AndroidUtilities.dp(10), AndroidUtilities.dp(7));
            ((LinearLayout.LayoutParams) view.getLayoutParams()).setMargins(AndroidUtilities.dp(14), AndroidUtilities.dp(3), AndroidUtilities.dp(14), AndroidUtilities.dp(3));
            WthihPaper.clickable(view, 0xffefe2c6, 6, () -> actions.openMessage(id));
        }
    }

    private void section(String title, JSONArray items, JSONObject sources, boolean open) {
        if (items == null || items.length() == 0) {
            return;
        }
        String name = title + " · " + items.length();
        final LinearLayout[] list = new LinearLayout[1];
        final TextView[] header = new TextView[1];
        header[0] = WthihPaper.tab(content, name + (open ? "  ▾" : "  ▸"), WthihPaper.BADGE, () -> {
            boolean show = list[0].getVisibility() != View.VISIBLE;
            list[0].setVisibility(show ? View.VISIBLE : View.GONE);
            header[0].setText(name + (show ? "  ▾" : "  ▸"));
        });
        list[0] = WthihPaper.page(content, WthihPaper.PAPER);
        ((LinearLayout.LayoutParams) list[0].getLayoutParams()).topMargin = 0;
        list[0].setVisibility(open ? View.VISIBLE : View.GONE);
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONArray ids = item.optJSONArray("ids");
            LinearLayout row = WthihPaper.column(context);
            list[0].addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            WthihPaper.text(row, "• " + item.optString("text"), 15, WthihPaper.INK, null);
            if (ids != null && ids.length() > 0) {
                int id = ids.optInt(0);
                String source = sources == null ? "" : sources.optString(String.valueOf(id));
                if (!source.isEmpty()) {
                    TextView line = WthihPaper.text(row, source + (ids.length() > 1 ? " · ещё " + (ids.length() - 1) : ""), 11, WthihPaper.SOFT, WthihPaper.mono());
                    line.setPadding(AndroidUtilities.dp(30), 0, AndroidUtilities.dp(18), AndroidUtilities.dp(5));
                }
                row.setBackground(Theme.getSelectorDrawable(0x22000000, false));
                row.setOnClickListener(v -> actions.openMessage(id));
            }
        }
    }
}
