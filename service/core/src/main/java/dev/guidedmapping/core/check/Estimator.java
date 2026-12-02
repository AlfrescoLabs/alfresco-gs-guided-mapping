package dev.guidedmapping.core.check;

/** Weighted ratio estimate: matching weight / all weight x total. Rounding is done by the UI. */
public final class Estimator {

    private Estimator() {}

    public static long estimate(long matchingWeight, long allWeight, long total) {
        if (allWeight <= 0 || matchingWeight <= 0) {
            return 0;
        }
        return Math.round((double) matchingWeight / allWeight * total);
    }

    /** Weighted share of matched items that have a value, in percent, rounded down. */
    public static int sharePercent(long withValueWeight, long matchedWeight) {
        if (matchedWeight <= 0) {
            return 0;
        }
        return (int) Math.floor(100.0 * withValueWeight / matchedWeight);
    }
}
