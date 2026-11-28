package com.noforeignland.routes;

/**
 * One point of a BoatPositionFix path: {"time":1717325854000,"lat":34.2016855,"lon":-77.8031987}
 */
public record PathPoint(Long time, Double lat, Double lon) {

    public boolean isValid() {
        return time != null && lat != null && lon != null
               && lat >= -90 && lat <= 90
               && lon >= -180 && lon <= 180;
    }
}
