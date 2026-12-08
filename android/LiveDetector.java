package local.airscanner.radar;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;

final class LiveDetector {
    private static final long HISTORY_MS = 3500;
    private static final long SWEEP_MOVE_MS = 550;
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    private final ArrayList<Float> left = new ArrayList<>(), right = new ArrayList<>();
    private long sweepStart, sideWindowMs, moveMs;
    private boolean sweeping;
    private int sweepDirection;
    private String sweepResult = "";
    private float peak = Float.NEGATIVE_INFINITY;

    private static final class Sample {
        final long time;
        final float strength;
        Sample(long time, float strength) { this.time = time; this.strength = strength; }
    }

    void reset() {
        history.clear();
        sweeping = false;
        sweepDirection = 0;
        sweepResult = "";
        peak = Float.NEGATIVE_INFINITY;
    }

    void add(long time, float strength, int smoothing) {
        if (!history.isEmpty() && time - history.getLast().time > 2400) history.clear();
        while (!history.isEmpty() && (history.size() >= 320 || time - history.getFirst().time > HISTORY_MS)) {
            history.removeFirst();
        }
        history.addLast(new Sample(time, strength));
        peak = Math.max(peak, level(smoothing));
        if (!sweeping) return;
        long elapsed = time - sweepStart;
        if (elapsed >= moveMs && elapsed < rightPromptAt() && left.size() < 160) left.add(strength);
        if (elapsed >= rightPromptAt() + moveMs && elapsed < sweepEndAt() && right.size() < 160) right.add(strength);
    }

    float level(int window) {
        if (history.isEmpty()) return Float.NaN;
        long last = history.getLast().time;
        ArrayList<Float> values = new ArrayList<>();
        for (java.util.Iterator<Sample> it = history.descendingIterator(); it.hasNext();) {
            Sample reading = it.next();
            if (last - reading.time > window) break;
            values.add(reading.strength);
        }
        return median(values);
    }

    float peak() { return peak; }

    float change(int window) {
        if (history.size() < 2) return 0;
        long last = history.getLast().time;
        ArrayList<Float> before = new ArrayList<>();
        long referenceAge = Math.max(300, window);
        for (Sample reading : history) {
            long age = last - reading.time;
            if (age >= referenceAge && age <= referenceAge + 1000) before.add(reading.strength);
        }
        if (before.isEmpty() && last - history.getFirst().time >= 180) {
            before.add(history.getFirst().strength);
        }
        return before.isEmpty() ? 0 : level(window) - median(before);
    }

    static int percent(float rssi, float strongestConfirmed) {
        final float floor = -105f;
        // A strong initial reference leaves useful room on the scale before a
        // target has a history. Only repeatable stronger readings raise its top.
        final float normalTop = -42f;
        float top = Math.max(normalTop, strongestConfirmed - 2f);
        return Math.round(100 * Math.max(0, Math.min(1, (rssi - floor) / (top - floor))));
    }

    void startSweep(long now, int cadence, int duration) {
        moveMs = duration == 0 ? SWEEP_MOVE_MS : Math.min(SWEEP_MOVE_MS, duration / 8);
        sideWindowMs = duration == 0 ? Math.max(1450, Math.min(4700, Math.round(cadence * 2.15f + 180)))
            : duration / 2 - moveMs;
        left.clear();
        right.clear();
        sweepStart = now;
        sweeping = true;
        sweepDirection = 0;
        sweepResult = "";
    }

    void cancelSweep() {
        sweeping = false;
        sweepDirection = 0;
        sweepResult = "";
    }

    boolean sweeping() { return sweeping; }
    int sweepSide(long now) {
        if (!sweeping) return sweepDirection;
        return now - sweepStart < rightPromptAt() ? -1 : 1;
    }

    String sweepMessage(long now, int sensitivity) {
        if (!sweeping) return sweepResult;
        long elapsed = now - sweepStart;
        if (elapsed < rightPromptAt()) return "←  Sweep the antenna left";
        if (elapsed < sweepEndAt()) return "Sweep the antenna right  →";
        sweeping = false;
        if (left.size() < 2 || right.size() < 2) return sweepResult = "Too few samples to compare.";
        float difference = median(left) - median(right);
        float noise = Math.max(Math.max(3, sensitivity), 1.1f * Math.max(spread(left), spread(right)));
        if (Math.abs(difference) < noise) return sweepResult = "Similar strength on both sides.";
        sweepDirection = difference > 0 ? -1 : 1;
        return sweepResult = (difference > 0 ? "←  Stronger on the left" : "Stronger on the right  →")
            + "  ·  " + Math.round(Math.abs(difference)) + " dB";
    }

    private long rightPromptAt() { return moveMs + sideWindowMs; }
    private long sweepEndAt() { return 2 * rightPromptAt(); }

    private static float median(ArrayList<Float> values) {
        Collections.sort(values);
        int i = values.size() / 2;
        return values.size() % 2 == 0 ? (values.get(i - 1) + values.get(i)) / 2f : values.get(i);
    }

    private static float spread(ArrayList<Float> sorted) {
        return sorted.get(sorted.size() * 3 / 4) - sorted.get(sorted.size() / 4);
    }
}
