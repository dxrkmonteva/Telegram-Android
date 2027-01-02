package org.telegram.ui.Wthih;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

/** The meaning index: cutting a chat into pieces, keeping their vectors small and comparing them. Pure Java. */
final class WthihIndex {

    private WthihIndex() {
    }

    static final int SIZE = 768;
    private static final int PIECE_CHARS = 900, PIECE_MESSAGES = 15, MESSAGE_CHARS = 2000, PAUSE = 2 * 3600;

    /** A run of neighbouring messages, embedded as one. */
    static final class Piece {
        int first, last;
        String text;
    }

    /** What one vector stands for: a run of messages, or a photo when first equals last in the photo file. */
    static final class Entry {
        final int first, last;
        final byte[] vector;

        Entry(int first, int last, byte[] vector) {
            this.first = first;
            this.last = last;
            this.vector = vector;
        }
    }

    static String document(String text) {
        return "title: none | text: " + text;
    }

    static String query(String text) {
        return "task: search result | query: " + text;
    }

    static boolean covered(TreeMap<Integer, Integer> ranges, int id) {
        java.util.Map.Entry<Integer, Integer> range = ranges.floorEntry(id);
        return range != null && id <= range.getValue();
    }

    static TreeMap<Integer, Integer> ranges(List<Entry> entries) {
        TreeMap<Integer, Integer> result = new TreeMap<>();
        for (Entry e : entries) {
            Integer end = result.get(e.first);
            if (end == null || end < e.last) {
                result.put(e.first, e.last);
            }
        }
        return result;
    }

    /**
     * The pieces still missing from the index, newest first, so that a run stopped by the daily limit
     * has already covered what matters most. Messages are oldest first.
     */
    static List<Piece> pieces(List<WthihCore.Msg> messages, TreeMap<Integer, Integer> done) {
        List<Piece> result = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Piece piece = null;
        int count = 0, date = 0;
        for (WthihCore.Msg m : messages) {
            boolean skip = covered(done, m.id);
            if (piece != null && (skip || count >= PIECE_MESSAGES || text.length() >= PIECE_CHARS || m.date - date > PAUSE)) {
                piece.text = text.toString();
                result.add(piece);
                piece = null;
            }
            if (skip) {
                continue;
            }
            if (piece == null) {
                piece = new Piece();
                piece.first = m.id;
                text.setLength(0);
                count = 0;
            }
            piece.last = m.id;
            date = m.date;
            count++;
            text.append(m.sender).append(": ")
                    .append(m.text.length() > MESSAGE_CHARS ? m.text.substring(0, MESSAGE_CHARS) : m.text).append('\n');
        }
        if (piece != null) {
            piece.text = text.toString();
            result.add(piece);
        }
        Collections.reverse(result);
        return result;
    }

    /** A unit vector in one byte per number. */
    static byte[] pack(float[] vector) {
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        byte[] result = new byte[vector.length];
        // Components of a long unit vector are small: stretch them to use the whole byte.
        for (int i = 0; i < vector.length && norm > 0; i++) {
            result[i] = (byte) Math.max(-127, Math.min(127, Math.round(vector[i] / norm * 800)));
        }
        return result;
    }

    static double cosine(byte[] a, byte[] b) {
        long dot = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length && i < b.length; i++) {
            dot += a[i] * b[i];
            aa += a[i] * a[i];
            bb += b[i] * b[i];
        }
        return aa == 0 || bb == 0 ? 0 : dot / Math.sqrt((double) aa * bb);
    }

    /** The closest entries, best first. */
    static List<Entry> nearest(List<Entry> entries, byte[] query, int limit) {
        final double[] score = new double[entries.size()];
        List<Integer> order = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            score[i] = cosine(entries.get(i).vector, query);
            order.add(i);
        }
        Collections.sort(order, (a, b) -> Double.compare(score[b], score[a]));
        List<Entry> result = new ArrayList<>();
        for (int i = 0; i < order.size() && i < limit; i++) {
            result.add(entries.get(order.get(i)));
        }
        return result;
    }

    static void append(File file, List<Entry> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(bytes);
        for (Entry e : entries) {
            data.writeInt(e.first);
            data.writeInt(e.last);
            data.write(e.vector, 0, SIZE);
        }
        // A write cut short earlier would shift everything after it: drop the incomplete tail first.
        long whole = file.length() - file.length() % (8 + SIZE);
        if (whole != file.length()) {
            try (java.io.RandomAccessFile tail = new java.io.RandomAccessFile(file, "rw")) {
                tail.setLength(whole);
            }
        }
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.write(bytes.toByteArray());
        }
    }

    static List<Entry> read(File file) throws IOException {
        List<Entry> result = new ArrayList<>();
        if (!file.isFile()) {
            return result;
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            for (long left = file.length() / (8 + SIZE); left > 0; left--) {
                int first = in.readInt(), last = in.readInt();
                byte[] vector = new byte[SIZE];
                in.readFully(vector);
                result.add(new Entry(first, last, vector));
            }
        } catch (EOFException ignore) {
        }
        return result;
    }
}
