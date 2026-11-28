package com.noforeignland.routes;

import com.noforeignland.common.base.util.NflLogger;
import com.noforeignland.common.base.util.geo.Haversine;
import org.locationtech.jts.geom.*;
import org.locationtech.jts.geom.impl.PackedCoordinateSequenceFactory;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.locationtech.jts.index.strtree.STRtree;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Detects segments that run across land, using OpenStreetMap's simplified land polygons (EPSG:3857 shapefile).
 * Points are sampled along the segment every land-tolerance-metres; the segment crosses land if two or more
 * consecutive interior samples are on land. End points are ignored, so boats anchored close in are kept.
 */
@Component
public class LandMask {

    private static final NflLogger log = NflLogger.getLogger(LandMask.class.getName());

    private static final double EARTH_RADIUS_M = 6378137d;
    private static final double MAX_LAT = 85.0511;
    private static final int SHAPE_POLYGON = 5;

    private final GeometryFactory geometryFactory = new GeometryFactory(PackedCoordinateSequenceFactory.DOUBLE_FACTORY);
    private final STRtree index = new STRtree();
    private final boolean enabled;
    private final double stepMetres;

    public LandMask(RoutesProperties properties) throws IOException {
        this.enabled = properties.landPolygonsPath() != null && !properties.landPolygonsPath().isBlank();
        this.stepMetres = properties.landToleranceMetres() > 0 ? properties.landToleranceMetres() : 250;
        if (enabled) {
            Path shp = Path.of(properties.landPolygonsPath()).toAbsolutePath();
            long start = System.currentTimeMillis();
            int rings = load(shp);
            index.build();
            log.info("Land mask: loaded %s rings from %s in %ss", rings, shp, (System.currentTimeMillis() - start) / 1000);
        } else {
            log.info("Land mask: disabled (no land-polygons-path)");
        }
    }

    public boolean crossesLand(PathPoint a, PathPoint b) {
        boolean crosses = false;
        if (enabled) {
            double lonDelta = b.lon() - a.lon();
            // take the short way round across the 180th meridian
            if (lonDelta > 180) {
                lonDelta -= 360;
            } else if (lonDelta < -180) {
                lonDelta += 360;
            }
            Envelope envelope = new Envelope(project(a.lat(), a.lon()), project(b.lat(), a.lon() + lonDelta));
            if (!index.query(envelope).isEmpty()) {
                double lengthMetres = Haversine.distanceKm(a.lat(), a.lon(), b.lat(), b.lon()) * 1000;
                int samples = (int) Math.ceil(lengthMetres / stepMetres);
                int run = 0;
                for (int i = 1; i < samples && !crosses; i++) {
                    double t = (double) i / samples;
                    double lat = a.lat() + (b.lat() - a.lat()) * t;
                    double lon = normaliseLon(a.lon() + lonDelta * t);
                    run = isLand(project(lat, lon)) ? run + 1 : 0;
                    crosses = run >= 2;
                }
            }
        }
        return crosses;
    }

    private boolean isLand(Coordinate point) {
        @SuppressWarnings("unchecked")
        List<PreparedGeometry> candidates = index.query(new Envelope(point));
        Point p = geometryFactory.createPoint(point);
        int containing = 0;
        for (PreparedGeometry ring : candidates) {
            if (ring.contains(p)) {
                containing++;
            }
        }
        // even-odd: inside an outer ring and not inside a hole
        return containing % 2 == 1;
    }

    private static Coordinate project(double lat, double lon) {
        double clampedLat = Math.max(-MAX_LAT, Math.min(MAX_LAT, lat));
        double x = EARTH_RADIUS_M * Math.toRadians(normaliseLon(lon));
        double y = EARTH_RADIUS_M * Math.log(Math.tan(Math.PI / 4 + Math.toRadians(clampedLat) / 2));
        return new Coordinate(x, y);
    }

    private static double normaliseLon(double lon) {
        double result = lon;
        if (result > 180) {
            result -= 360;
        } else if (result < -180) {
            result += 360;
        }
        return result;
    }

    /**
     * Minimal shapefile reader for polygon records: each ring is indexed as its own polygon (holes resolved by even-odd).
     */
    private int load(Path shp) throws IOException {
        int rings = 0;
        try (FileChannel channel = FileChannel.open(shp, StandardOpenOption.READ)) {
            ByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, Files.size(shp));
            buffer.position(100); // skip the file header
            while (buffer.remaining() > 8) {
                buffer.order(ByteOrder.BIG_ENDIAN);
                buffer.getInt(); // record number
                int contentBytes = buffer.getInt() * 2;
                int recordEnd = buffer.position() + contentBytes;
                buffer.order(ByteOrder.LITTLE_ENDIAN);
                int shapeType = buffer.getInt();
                if (shapeType == SHAPE_POLYGON) {
                    rings += readPolygon(buffer);
                }
                buffer.position(recordEnd);
            }
        }
        return rings;
    }

    private int readPolygon(ByteBuffer buffer) {
        buffer.position(buffer.position() + 32); // bounding box
        int numParts = buffer.getInt();
        int numPoints = buffer.getInt();
        int[] parts = new int[numParts + 1];
        for (int i = 0; i < numParts; i++) {
            parts[i] = buffer.getInt();
        }
        parts[numParts] = numPoints;
        double[] xy = new double[numPoints * 2];
        for (int i = 0; i < xy.length; i++) {
            xy[i] = buffer.getDouble();
        }
        int added = 0;
        for (int part = 0; part < numParts; part++) {
            int count = parts[part + 1] - parts[part];
            if (count >= 4) {
                double[] ring = new double[count * 2];
                System.arraycopy(xy, parts[part] * 2, ring, 0, count * 2);
                CoordinateSequence sequence = PackedCoordinateSequenceFactory.DOUBLE_FACTORY.create(ring, 2);
                Polygon polygon = geometryFactory.createPolygon(geometryFactory.createLinearRing(sequence));
                index.insert(polygon.getEnvelopeInternal(), PreparedGeometryFactory.prepare(polygon));
                added++;
            }
        }
        return added;
    }
}
