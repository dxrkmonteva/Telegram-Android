package org.telegram.ui.Wthih;

/** Which messages to analyse. Zero means "no limit on this side". */
final class WthihRange {

    int afterId;
    int fromId;
    int toId;
    int fromDate;
    int toDate;
    int maxCount;
    String label = "";

    static WthihRange unread(int readMaxId) {
        WthihRange r = new WthihRange();
        r.afterId = readMaxId;
        r.label = "Непрочитанные";
        return r;
    }

    static WthihRange last(int count) {
        WthihRange r = new WthihRange();
        r.maxCount = count;
        r.label = "Последние " + count;
        return r;
    }

    static WthihRange between(int a, int b) {
        WthihRange r = new WthihRange();
        r.fromId = Math.min(a, b);
        r.toId = Math.max(a, b);
        r.label = "Выбранный отрывок";
        return r;
    }

    static WthihRange dates(int from, int to, String label) {
        WthihRange r = new WthihRange();
        r.fromDate = from;
        r.toDate = to;
        r.label = label;
        return r;
    }
}
