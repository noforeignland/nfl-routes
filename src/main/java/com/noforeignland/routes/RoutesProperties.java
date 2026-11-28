package com.noforeignland.routes;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("nfl.routes")
public record RoutesProperties(
        String outputDir,
        String tippecanoePath,
        int tippecanoeMaxThreads,
        int minZoom,
        int maxZoom,
        double minSpeedKn,
        double maxSpeedKn,
        double maxGapHours,
        double maxGapNm,
        String landPolygonsPath,
        double landToleranceMetres) {
}
