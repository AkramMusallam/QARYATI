package com.qaryati.service;

public record Coordinates(double latitude, double longitude, String attribution) {

    public static final String OSM_ATTRIBUTION =
            "Data © OpenStreetMap contributors, ODbL 1.0 (https://www.openstreetmap.org/copyright)";

    public Coordinates {
        if (attribution == null || attribution.isBlank()) {
            attribution = OSM_ATTRIBUTION;
        }
    }

    public Coordinates(double latitude, double longitude) {
        this(latitude, longitude, OSM_ATTRIBUTION);
    }
}
