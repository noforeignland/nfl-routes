package com.noforeignland.routes;

import com.noforeignland.common.base.util.geo.Haversine;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Splits one boat's points into track lines, dropping segments that are gaps, stationary, spikes or cross land.
 */
@Component
public class BoatTrackProcessor {

    private static final double HOUR_MS = 3_600_000d;

    private final RoutesProperties properties;
    private final LandMask landMask;
    private final long maxGapMs;
    private final SegmentStats stats = new SegmentStats();

    public BoatTrackProcessor(RoutesProperties properties, LandMask landMask) {
        this.properties = properties;
        this.landMask = landMask;
        this.maxGapMs = Math.round(properties.maxGapHours() * HOUR_MS);
    }

    /**
     * A run of consecutive kept segments within one month.
     *
     * @param month 1-12
     */
    public record TrackLine(int month, List<PathPoint> points) {
    }

    /**
     * Splits a boat's track into lines wherever a segment is filtered out or the month changes.
     */
    public List<TrackLine> tracksForBoat(List<PathPoint> points) {
        List<PathPoint> sorted = dedupeByTime(points);
        List<TrackLine> lines = new ArrayList<>();
        List<PathPoint> current = new ArrayList<>();
        int currentMonth = 0;
        for (int i = 0; i < sorted.size() - 1; i++) {
            PathPoint a = sorted.get(i);
            PathPoint b = sorted.get(i + 1);
            int month = month(a.time());
            boolean kept = classifySegment(a, b);
            if (!kept || month != currentMonth) {
                closeLine(lines, current, currentMonth);
                current = new ArrayList<>();
            }
            if (kept) {
                if (current.isEmpty()) {
                    current.add(a);
                }
                current.add(b);
                currentMonth = month;
            }
        }
        closeLine(lines, current, currentMonth);
        return lines;
    }

    public SegmentStats getStats() {
        return stats;
    }

    /**
     * Applies the gap, stationary, spike and land filters and records the outcome in the stats.
     *
     * @return true if the segment is kept
     */
    private boolean classifySegment(PathPoint a, PathPoint b) {
        long durationMs = b.time() - a.time();
        double distanceNm = Haversine.distanceNm(a.lat(), a.lon(), b.lat(), b.lon());
        double speedKn = distanceNm / (durationMs / HOUR_MS);
        boolean kept = false;

        if (durationMs > maxGapMs || distanceNm > properties.maxGapNm()) {
            stats.gap++;
        } else if (speedKn < properties.minSpeedKn()) {
            stats.stationary++;
        } else if (speedKn > properties.maxSpeedKn()) {
            stats.spike++;
        } else if (landMask.crossesLand(a, b)) {
            stats.land++;
        } else {
            stats.kept++;
            kept = true;
        }
        return kept;
    }

    /**
     * Valid points in time order, keeping one point per timestamp (so every segment has a positive duration).
     */
    private static List<PathPoint> dedupeByTime(List<PathPoint> points) {
        List<PathPoint> sorted = points.stream()
                .filter(PathPoint::isValid)
                .sorted(Comparator.comparing(PathPoint::time))
                .toList();
        List<PathPoint> deduped = new ArrayList<>(sorted.size());
        for (PathPoint point : sorted) {
            if (deduped.isEmpty() || !deduped.getLast().time().equals(point.time())) {
                deduped.add(point);
            }
        }
        return deduped;
    }

    private static void closeLine(List<TrackLine> lines, List<PathPoint> points, int month) {
        if (points.size() >= 2) {
            lines.add(new TrackLine(month, points));
        }
    }

    /**
     * @return 1 (January) to 12 (December), UTC
     */
    private static int month(long timeMs) {
        return Instant.ofEpochMilli(timeMs).atZone(ZoneOffset.UTC).getMonthValue();
    }

    public static class SegmentStats {
        long kept;
        long gap;
        long stationary;
        long spike;
        long land;

        @Override
        public String toString() {
            return String.format("kept: %s, gap: %s, stationary: %s, spike: %s, crosses land: %s",
                    kept, gap, stationary, spike, land);
        }
    }
}
