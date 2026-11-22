package com.nododiiiii.ponderer.exporter;

import java.util.*;

/** Merge disjoint line edits within one generated method. Offsets refer to the common ancestor. */
final class SourceLineMerge {
    private record Edit(int start, int end, List<String> lines) {}
    private SourceLineMerge() {}

    static String merge(String method, String before, String edited, String current) {
        String newline = current.contains("\r\n") ? "\r\n" : "\n";
        List<String> base = before.lines().toList();
        List<String> ours = edited.lines().toList();
        List<String> disk = current.lines().toList();
        if (base.equals(ours) || disk.equals(ours)) return current;
        if (base.equals(disk)) return String.join(newline, ours);
        var changes = new ArrayList<Edit>();
        var external = diff(base, disk);
        for (Edit edit : diff(base, ours)) {
            if (external.contains(edit)) continue;
            for (Edit other : external) {
                if (overlap(base, edit, other) || overlap(base, other, edit))
                    throw new IllegalArgumentException(method + " (line " + (edit.start + 1) + ")");
            }
            changes.add(edit);
        }
        changes.addAll(external);
        changes.sort(Comparator.comparingInt(Edit::start).thenComparingInt(Edit::end));
        var result = new ArrayList<String>();
        int cursor = 0;
        for (Edit edit : changes) {
            result.addAll(base.subList(cursor, edit.start));
            result.addAll(edit.lines);
            cursor = edit.end;
        }
        result.addAll(base.subList(cursor, base.size()));
        return String.join(newline, result);
    }

    private static boolean overlap(List<String> base, Edit a, Edit b) {
        int start = a.start, end = a.end;
        if (start == end && b.start == b.end && start == b.start) return true;
        // A deletion in a run of identical calls has several equally valid alignments.
        if (a.lines.isEmpty() && start < end) {
            int length = end - start;
            while (start > 0 && base.get(start - 1).equals(base.get(start + length - 1))) start--;
            while (end < base.size() && base.get(end).equals(base.get(end - length))) end++;
        }
        return start < b.end && b.start < end;
    }

    private static List<Edit> diff(List<String> base, List<String> changed) {
        int prefix = 0, end = base.size(), nextEnd = changed.size();
        while (prefix < end && prefix < nextEnd && base.get(prefix).equals(changed.get(prefix))) prefix++;
        while (end > prefix && nextEnd > prefix && base.get(end - 1).equals(changed.get(nextEnd - 1))) {
            end--;
            nextEnd--;
        }
        int n = end - prefix, m = nextEnd - prefix;
        if (n == 0 && m == 0) return List.of();
        // For a very large rewrite, keep one conservative edit instead of allocating an unbounded LCS table.
        if (n == 0 || m == 0 || (long)(n + 1) * (m + 1) > 1_000_000)
            return List.of(new Edit(prefix, end, changed.subList(prefix, nextEnd)));
        int[][] common = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int k = m - 1; k >= 0; k--)
            common[i][k] = base.get(prefix + i).equals(changed.get(prefix + k))
                ? 1 + common[i + 1][k + 1] : Math.max(common[i + 1][k], common[i][k + 1]);
        var edits = new ArrayList<Edit>();
        int i = 0, k = 0;
        while (i < n || k < m) {
            int start = i, next = k;
            while ((i < n || k < m) && !(i < n && k < m && base.get(prefix + i).equals(changed.get(prefix + k)))) {
                if (k == m || (i < n && common[i + 1][k] >= common[i][k + 1])) i++;
                else k++;
            }
            if (i - start == k - next) {
                // Adjacent line replacements can share one edit with the other side.
                for (int offset = 0; offset < i - start; offset++)
                    edits.add(new Edit(prefix + start + offset, prefix + start + offset + 1, List.of(changed.get(prefix + next + offset))));
            } else {
                edits.add(new Edit(prefix + start, prefix + i, changed.subList(prefix + next, prefix + k)));
            }
            if (i < n && k < m) { i++; k++; }
        }
        return edits;
    }
}
