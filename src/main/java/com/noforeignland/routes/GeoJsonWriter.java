package com.noforeignland.routes;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes newline-delimited GeoJSON for tippecanoe: one feature per track line, carrying only its month
 * (no boat details) and the zoom range to build it for.
 */
@Component
public class GeoJsonWriter {

    private final RoutesProperties properties;

    public GeoJsonWriter(RoutesProperties properties) {
        this.properties = properties;
    }

    /**
     * Lines crossing the 180th meridian are split there into a MultiLineString, otherwise the map draws them the
     * long way round the world.
     */
    public void writeTrack(Writer writer, BoatTrackProcessor.TrackLine track) {
        List<List<double[]>> parts = splitAtAntimeridian(track.points());
        StringBuilder line = new StringBuilder(64 + track.points().size() * 24);
        line.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"")
                .append(parts.size() == 1 ? "LineString" : "MultiLineString")
                .append("\",\"coordinates\":");
        if (parts.size() == 1) {
            appendLineCoordinates(line, parts.getFirst());
        } else {
            line.append('[');
            for (int i = 0; i < parts.size(); i++) {
                line.append(i == 0 ? "" : ",");
                appendLineCoordinates(line, parts.get(i));
            }
            line.append(']');
        }
        line.append("},\"properties\":{\"m\":").append(track.month())
                .append("},\"tippecanoe\":{\"minzoom\":").append(properties.minZoom())
                .append(",\"maxzoom\":").append(properties.maxZoom())
                .append("}}\n");
        try {
            writer.write(line.toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @return the line as one or more parts of [lon, lat] pairs, split where it crosses the 180th meridian
     */
    static List<List<double[]>> splitAtAntimeridian(List<PathPoint> points) {
        List<List<double[]>> parts = new ArrayList<>();
        List<double[]> current = new ArrayList<>();
        PathPoint previous = null;
        for (PathPoint point : points) {
            if (previous != null && Math.abs(point.lon() - previous.lon()) > 180) {
                // the edge the previous point is nearest to, and the latitude where the line crosses it
                double edge = previous.lon() > 0 ? 180 : -180;
                double unwrappedLon = point.lon() + (edge > 0 ? 360 : -360);
                double t = (edge - previous.lon()) / (unwrappedLon - previous.lon());
                double crossingLat = previous.lat() + (point.lat() - previous.lat()) * t;
                current.add(new double[]{edge, crossingLat});
                parts.add(current);
                current = new ArrayList<>();
                current.add(new double[]{-edge, crossingLat});
            }
            current.add(new double[]{point.lon(), point.lat()});
            previous = point;
        }
        parts.add(current);
        return parts;
    }

    private static void appendLineCoordinates(StringBuilder line, List<double[]> coordinates) {
        line.append('[');
        for (int i = 0; i < coordinates.size(); i++) {
            double[] c = coordinates.get(i);
            line.append(i == 0 ? "[" : ",[").append(round(c[0])).append(',').append(round(c[1])).append(']');
        }
        line.append(']');
    }

    private static double round(double value) {
        return Math.round(value * 100_000d) / 100_000d;
    }
}
