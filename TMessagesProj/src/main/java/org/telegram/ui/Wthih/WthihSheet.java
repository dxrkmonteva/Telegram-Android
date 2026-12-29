package org.telegram.ui.Wthih;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bottom sheet with progress, the analysis itself and questions about it. */
class WthihSheet {

    interface Actions {
        void openMessage(int id);
        void cancel();
        void refresh(boolean force);
        void delete(JSONObject report);
        void ask(JSONObject report, String question, WthihEngine.Answer callback);
    }

    final BottomSheet sheet;
    private final Context context;
    private final Theme.ResourcesProvider resourcesProvider;
    private final Actions actions;
    private final LinearLayout content;
    private TextView status;
    /** The report on screen. */
    JSONObject current;

    WthihSheet(Context context, Theme.ResourcesProvider resourcesProvider, Actions actions) {
        this.context = context;
        this.resourcesProvider = resourcesProvider;
        this.actions = actions;
        sheet = new BottomSheet(context, true, resourcesProvider);
        sheet.setAllowNestedScroll(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(16));
        NestedScrollView scroll = new NestedScrollView(context);
        scroll.addView(content);
        sheet.setCustomView(scroll);
    }

    private int color(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private TextView text(CharSequence value, int size, int colorKey, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color(colorKey));
        if (bold) {
            view.setTypeface(AndroidUtilities.bold());
        }
        view.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(5), AndroidUtilities.dp(21), AndroidUtilities.dp(5));
        content.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    private TextView button(CharSequence value, Runnable action) {
        TextView view = text(value, 15, Theme.key_dialogTextBlue2, true);
        view.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(11), AndroidUtilities.dp(21), AndroidUtilities.dp(11));
        view.setBackground(Theme.getSelectorDrawable(color(Theme.key_listSelector), false));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    void showProgress(String value) {
        content.removeAllViews();
        text("Что тут происходит?", 20, Theme.key_dialogTextBlack, true);
        status = text(value, 15, Theme.key_dialogTextGray3, false);
        button("Отменить", () -> {
            actions.cancel();
            sheet.dismiss();
        });
    }

    void setStatus(String value) {
        if (status != null) {
            status.setText(value);
        }
    }

    void showError(String message) {
        content.removeAllViews();
        status = null;
        text("Не получилось", 20, Theme.key_dialogTextBlack, true);
        text(message, 15, Theme.key_dialogTextBlack, false);
        button("Закрыть", sheet::dismiss);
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
        text("Что тут происходит?", 20, Theme.key_dialogTextBlack, true);
        String info = saved.optString("label") + " · сообщений: " + saved.optInt("count")
                + (fromCache ? " · сохранённый разбор от " + LocaleController.formatDateTime(saved.optLong("created") / 1000, false) : "");
        text(info, 13, Theme.key_dialogTextGray3, false);
        outdated = button("Переписка изменилась — обновить разбор", () -> actions.refresh(false));
        outdated.setVisibility(View.GONE);
        if (saved.optBoolean("truncated")) {
            text("Диапазон слишком большой: взяты последние " + saved.optInt("count") + " сообщений.", 14, Theme.key_text_RedRegular, false);
        }
        if (!report.optString("note").isEmpty()) {
            text("⚠ " + report.optString("note"), 14, Theme.key_dialogTextGray3, false);
        }
        text(report.optString("summary"), 16, Theme.key_dialogTextBlack, false).setTextIsSelectable(true);

        for (String[] section : WthihCore.SECTIONS) {
            section(section[1], report.optJSONArray(section[0]));
        }
        if (local != null) {
            section("Ещё без твоего ответа", local.optJSONArray("unanswered"));
            section("Ссылки", local.optJSONArray("links"));
            section("Файлы", local.optJSONArray("files"));
        }

        text("Вопрос по этой переписке", 14, Theme.key_dialogTextBlue2, true).setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(18), AndroidUtilities.dp(21), 0);
        EditText input = new EditText(context);
        input.setHint("Например: что решили про пятницу?");
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(color(Theme.key_dialogTextBlack));
        input.setHintTextColor(color(Theme.key_dialogTextGray3));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        content.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 17, 0, 17, 0));
        LinearLayout answers = new LinearLayout(context);
        answers.setOrientation(LinearLayout.VERTICAL);
        content.addView(answers, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final boolean[] asking = new boolean[1];
        Runnable send = () -> {
            String question = input.getText().toString().trim();
            if (question.isEmpty() || asking[0]) {
                return;
            }
            asking[0] = true;
            AndroidUtilities.hideKeyboard(input);
            TextView answer = answer(answers, "Думаю…");
            actions.ask(saved, question, (value, ok) -> {
                asking[0] = false;
                answer.setText(question + "\n\n" + value);
                if (ok) {
                    input.setText("");
                    linkIds(answers, value);
                }
            });
        };
        input.setOnEditorActionListener((v, actionId, event) -> {
            send.run();
            return true;
        });
        button("Спросить", send);

        button("Разобрать заново (потратит запросы)", () -> actions.refresh(true));
        button("Удалить этот разбор", () -> {
            actions.delete(saved);
            sheet.dismiss();
        });
    }

    private void section(String title, JSONArray items) {
        if (items == null || items.length() == 0) {
            return;
        }
        text(title, 14, Theme.key_dialogTextBlue2, true).setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(18), AndroidUtilities.dp(21), AndroidUtilities.dp(2));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONArray ids = item.optJSONArray("ids");
            TextView view = text("• " + item.optString("text"), 15, Theme.key_dialogTextBlack, false);
            if (ids != null && ids.length() > 0) {
                int id = ids.optInt(0);
                view.setBackground(Theme.getSelectorDrawable(color(Theme.key_listSelector), false));
                view.setOnClickListener(v -> actions.openMessage(id));
            }
        }
    }

    private TextView answer(LinearLayout parent, String value) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        view.setTextColor(color(Theme.key_dialogTextBlack));
        view.setTextIsSelectable(true);
        view.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(8), AndroidUtilities.dp(21), AndroidUtilities.dp(4));
        parent.addView(view, 0, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    private void linkIds(LinearLayout parent, String value) {
        Matcher matcher = Pattern.compile("#(\\d{1,9})").matcher(value);
        LinearLayout row = new LinearLayout(context);
        row.setPadding(AndroidUtilities.dp(13), 0, AndroidUtilities.dp(13), 0);
        for (int n = 0; n < 4 && matcher.find(); n++) {
            int id = Integer.parseInt(matcher.group(1));
            TextView link = new TextView(context);
            link.setText("→ #" + id);
            link.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            link.setTextColor(color(Theme.key_dialogTextBlue2));
            link.setGravity(Gravity.CENTER);
            link.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
            link.setOnClickListener(v -> actions.openMessage(id));
            row.addView(link);
        }
        parent.addView(row, 1);
    }
}
