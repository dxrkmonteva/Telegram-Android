package org.telegram.ui.Wthih;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Search over the saved archive and the numbers shown before a download. Pure Java. */
final class WthihSearch {

    private WthihSearch() {
    }

    // Longest first, so that the whole ending is cut.
    private static final String[] ENDINGS = {
            "иями", "ями", "ами", "ого", "его", "ому", "ему", "ыми", "ими", "ешь", "ишь", "ете", "ите", "ала", "яла",
            "али", "яли", "ило", "ила", "или", "ать", "ять", "ить", "еть", "уть", "ться", "тся", "ах", "ях", "ам", "ям",
            "ом", "ем", "ой", "ей", "ий", "ый", "ая", "яя", "ое", "ее", "ые", "ие", "ых", "их", "ую", "юю", "ов", "ев",
            "ет", "ит", "ут", "ют", "ат", "ят", "ал", "ял", "ил", "ел", "ла", "ли", "ло",
            "а", "я", "о", "е", "ы", "и", "у", "ю", "ь", "й", "л"};

    private static final Set<String> STOP = new HashSet<>();

    static {
        Collections.addAll(STOP, ("и в во не что он на я с со как а то все она так его но да ты к у же вы за бы по только ее мне "
                + "было вот от меня еще нет о из ему теперь когда даже ну ли если уже или ни быть был него до вас нибудь опять уж "
                + "вам ведь там потом себя ничего ей может они тут где есть надо ней для мы тебя их чем была сам чтоб без будто чего "
                + "раз тоже себе под будет ж тогда кто этот того потому этого какой ним этом один мой тем чтобы нее были куда зачем "
                + "всех можно при об хоть после над больше тот через эти нас про всего них какая много разве эту моя свою этой перед "
                + "том такой им более всегда конечно всю между это кем the a an of to in on is are and or what when who").split(" "));
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    static List<String> tokens(String value) {
        List<String> result = new ArrayList<>();
        String text = normalize(value);
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean word = i < text.length() && Character.isLetterOrDigit(text.charAt(i));
            if (word && start < 0) {
                start = i;
            } else if (!word && start >= 0) {
                result.add(text.substring(start, i));
                start = -1;
            }
        }
        return result;
    }

    /** The word without its ending, never shorter than three letters. */
    static String stem(String word) {
        if (word.endsWith("ся") && word.length() > 5 || word.endsWith("сь") && word.length() > 5) {
            word = word.substring(0, word.length() - 2);
        }
        for (String ending : ENDINGS) {
            if (word.length() - ending.length() >= 3 && word.endsWith(ending)) {
                return word.substring(0, word.length() - ending.length());
            }
        }
        return word;
    }

    /** True when one letter was added, dropped, replaced or two neighbours swapped. */
    static boolean almost(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) {
            return false;
        }
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        if (a.length() == b.length()) {
            if (i == a.length() || a.substring(i + 1).equals(b.substring(i + 1))) {
                return true;
            }
            return i + 1 < a.length() && a.charAt(i) == b.charAt(i + 1) && a.charAt(i + 1) == b.charAt(i)
                    && a.substring(i + 2).equals(b.substring(i + 2));
        }
        String shorter = a.length() < b.length() ? a : b, longer = a.length() < b.length() ? b : a;
        return shorter.substring(i).equals(longer.substring(i + 1));
    }

    /** How well a word from a message matches a searched stem: 0 when it does not. */
    static float match(String word, String stem) {
        String own = stem(word);
        if (own.equals(stem)) {
            return 1f;
        }
        if (stem.length() >= 3 && word.startsWith(stem)) {
            return 0.8f;
        }
        // Typos: only in words long enough for one wrong letter not to change the meaning.
        if (stem.length() >= 5 && own.length() >= 4 && own.charAt(0) == stem.charAt(0) && almost(own, stem)) {
            return 0.5f;
        }
        return 0;
    }

    static List<String> stems(List<String> queries) {
        Set<String> result = new LinkedHashSet<>();
        for (String query : queries) {
            for (String word : tokens(query)) {
                if (word.length() >= 2 && !STOP.contains(word)) {
                    result.add(stem(word));
                }
            }
        }
        return new ArrayList<>(result);
    }

    /**
     * Indexes of the best matching texts, best first. Rare words weigh more, several different words
     * in one message weigh much more than one repeated, and equal scores prefer newer messages.
     */
    static List<Integer> rank(List<String> texts, List<String> queries, int limit) {
        List<String> wanted = stems(queries);
        if (wanted.isEmpty()) {
            return new ArrayList<>();
        }
        int terms = wanted.size();
        Map<String, float[]> known = new HashMap<>();
        float[][] found = new float[texts.size()][];
        int[] frequency = new int[terms];
        int[] length = new int[texts.size()];
        for (int i = 0; i < texts.size(); i++) {
            List<String> words = tokens(texts.get(i));
            length[i] = words.size();
            float[] own = null;
            for (String word : words) {
                float[] weights = known.get(word);
                if (weights == null) {
                    weights = new float[terms];
                    for (int t = 0; t < terms; t++) {
                        weights[t] = match(word, wanted.get(t));
                    }
                    known.put(word, weights);
                }
                for (int t = 0; t < terms; t++) {
                    if (weights[t] > 0) {
                        if (own == null) {
                            own = new float[terms];
                        }
                        own[t] = Math.max(own[t], weights[t]);
                    }
                }
            }
            found[i] = own;
            for (int t = 0; own != null && t < terms; t++) {
                if (own[t] > 0) {
                    frequency[t]++;
                }
            }
        }
        final float[] score = new float[texts.size()];
        List<Integer> hits = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            if (found[i] == null) {
                continue;
            }
            int different = 0;
            for (int t = 0; t < terms; t++) {
                if (found[i][t] > 0) {
                    different++;
                    score[i] += found[i][t] * (float) Math.log(1 + (double) texts.size() / frequency[t]);
                }
            }
            score[i] *= different / (1f + length[i] / 200f);
            hits.add(i);
        }
        Collections.sort(hits, (a, b) -> score[a] != score[b] ? Float.compare(score[b], score[a]) : b - a);
        return new ArrayList<>(hits.subList(0, Math.min(limit, hits.size())));
    }

    /** The hits with their neighbours, in order, without repeats. */
    static List<Integer> around(List<Integer> hits, int size, int before, int after) {
        java.util.TreeSet<Integer> result = new java.util.TreeSet<>();
        for (int hit : hits) {
            for (int i = Math.max(0, hit - before); i <= Math.min(size - 1, hit + after); i++) {
                result.add(i);
            }
        }
        return new ArrayList<>(result);
    }

    // Estimates shown before a download. Rough on purpose.

    /** Seconds one message and one full photo take, before anything is measured. */
    static final double PER_MESSAGE = 0.011, PER_PHOTO = 0.7;

    static int seconds(int messages, int sharpPhotos) {
        return left(messages, sharpPhotos, PER_MESSAGE, PER_PHOTO);
    }

    static int left(int messages, int photos, double perMessage, double perPhoto) {
        return (int) Math.round(Math.max(0, messages) * perMessage + Math.max(0, photos) * perPhoto);
    }

    static long bytes(int messages, int sharpPhotos) {
        // Compressed text with tiny previews, plus full-size copies of the chosen photos.
        return messages * 220L + sharpPhotos * 150_000L;
    }

    static String time(int seconds) {
        if (seconds < 60) {
            return "меньше минуты";
        }
        if (seconds < 3600) {
            return "около " + (seconds + 30) / 60 + " мин";
        }
        return "около " + seconds / 3600 + " ч " + seconds % 3600 / 60 + " мин";
    }

    static String size(long bytes) {
        if (bytes < 1_000_000) {
            return Math.max(1, bytes / 1000) + " КБ";
        }
        if (bytes < 1_000_000_000) {
            return Math.round(bytes / 1_000_000f) + " МБ";
        }
        return String.format(Locale.US, "%.1f ГБ", bytes / 1e9f);
    }
}
