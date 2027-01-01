package org.telegram.ui.Wthih;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** "What to analyse?" as big tiles; unread messages come first, with their number. */
final class WthihMenu {

    static final int UNREAD = 0, LAST_100 = 1, LAST_500 = 2, TODAY = 3, DATES = 4, SAVED = 5, HALL = 6, VERDICT = 7, SETTINGS = 8, YEAR = 9, DOSSIER = 10, PREDICT = 11, ARCHIVE = 12, PAIR = 13, BRIEF = 14, ARCHIVE_STORE = 15;

    private static final String[][] TILES = {
            {"💯", "Последние 100"}, {"📚", "Последние 500"}, {"☀️", "За сегодня"}, {"📅", "Выбрать даты"},
            {"🗂", "Сохранённые"}, {"🏆", "Зал славы"}, {"📇", "Досье"}, {"🔮", "Предсказания"},
            {"🔎", "Спросить архив"}, {"☕️", "Сводка по чатам"}, {"👥", "Дело на двоих"}, {"🗄", "Архив чатов"},
            {"⚖️", "Кто прав?"}, {"⚙️", "Настройки"},
    };
    /** What each tile picks, in the order of TILES. */
    private static final int[] PICKS = {LAST_100, LAST_500, TODAY, DATES, SAVED, HALL, DOSSIER, PREDICT, ARCHIVE, BRIEF, PAIR, ARCHIVE_STORE, VERDICT, SETTINGS};

    interface OnPick {
        void pick(int index);
    }

    private WthihMenu() {
    }

    static void show(Context context, Theme.ResourcesProvider resources, int unread, OnPick onPick) {
        LinearLayout content = WthihPaper.column(context);
        BottomSheet sheet = WthihPaper.sheet(context, resources, content);
        WthihPaper.text(content, "Что разобрать?", 24, WthihPaper.INK, WthihPaper.stamp()).setGravity(Gravity.CENTER);

        TextView first = WthihPaper.text(content,
                unread > 0 ? "📬  Непрочитанные · " + unread : "📭  Непрочитанных нет", 19,
                unread > 0 ? WthihPaper.PAPER : WthihPaper.SOFT, WthihPaper.stamp());
        first.setGravity(Gravity.CENTER);
        first.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(18), AndroidUtilities.dp(12), AndroidUtilities.dp(18));
        ((LinearLayout.LayoutParams) first.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
        WthihPaper.clickable(first, unread > 0 ? WthihPaper.RED : 0xffe8d3a8, 12, () -> {
            if (unread > 0) {
                sheet.dismiss();
                onPick.pick(UNREAD);
            }
        });

        LinearLayout row = null;
        for (int i = 0; i < TILES.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(context);
                row.setPadding(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8), 0);
                content.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
            final int index = PICKS[i];
            TextView tile = new TextView(context);
            tile.setText(TILES[i][0] + "\n" + TILES[i][1]);
            tile.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 16);
            tile.setTextColor(WthihPaper.INK);
            tile.setTypeface(WthihPaper.marck());
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12));
            WthihPaper.clickable(tile, WthihPaper.PAPER, 12, () -> {
                sheet.dismiss();
                onPick.pick(index);
            });
            row.addView(tile, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.FILL_VERTICAL, 4, 4, 4, 4));
        }
        if (WthihStore.winter()) {
            WthihPaper.button(content, "🎄 Дело года", WthihPaper.BADGE, () -> {
                sheet.dismiss();
                onPick.pick(YEAR);
            });
        }
        WthihPaper.text(content, "Запросов к Gemini сегодня: " + WthihStore.requestsToday(), 12, WthihPaper.SOFT, WthihPaper.mono())
                .setGravity(Gravity.CENTER);
        sheet.show();
    }
}
