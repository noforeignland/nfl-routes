package com.noforeignland.routes;

import com.noforeignland.common.base.util.NflLogger;
import com.noforeignland.common.base.util.geo.Haversine;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Logs the total distance sailed by all boats (started by CalcTotalMilesMain instead of building tiles).
 * Uses every fix, including single positions without a path. A leg between consecutive positions counts if its
 * average speed is plausible for sailing (between the configured minimum and maximum speeds), however long it is:
 * that leaves out drift at anchor, GPS spikes, and boats moved by road or ship. Nothing is written or published.
 */
@Component
@ConditionalOnProperty(name = "nfl.routes.task", havingValue = "distance")
public class DistanceJob implements ApplicationRunner {

    private static final NflLogger log = NflLogger.getLogger(DistanceJob.class.getName());
    private static final double HOUR_MS = 3_600_000d;

    private final RoutesProperties properties;
    private final TrackPointReader reader;

    public DistanceJob(RoutesProperties properties, TrackPointReader reader) {
        this.properties = properties;
        this.reader = reader;
    }

    @Override
    public void run(ApplicationArguments args) {
        double[] totalNm = {0};
        log.info("Distance: reading all fixes...");
        TrackPointReader.ReadStats readStats = reader.streamAllBoatPositions(
                (boatId, points) -> totalNm[0] += distanceNm(points));
        log.info("Distance: read %s", readStats);
        log.info("Distance: total sailed %,.0f nm", totalNm[0]);
    }

    private double distanceNm(List<PathPoint> points) {
        List<PathPoint> sorted = points.stream()
                .filter(PathPoint::isValid)
                .sorted(Comparator.comparing(PathPoint::time))
                .toList();
        double total = 0;
        for (int i = 0; i < sorted.size() - 1; i++) {
            PathPoint a = sorted.get(i);
            PathPoint b = sorted.get(i + 1);
            long durationMs = b.time() - a.time();
            if (durationMs > 0) {
                double legNm = Haversine.distanceNm(a.lat(), a.lon(), b.lat(), b.lon());
                double speedKn = legNm / (durationMs / HOUR_MS);
                if (speedKn >= properties.minSpeedKn() && speedKn <= properties.maxSpeedKn()) {
                    total += legNm;
                }
            }
        }
        return total;
    }
}
