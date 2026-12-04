package com.qaryati.desktop;

import java.util.List;

final class DesktopFields {
    enum Kind { TEXT, MULTILINE, INTEGER, DECIMAL, CHOICE, PASSWORD }

    record Field(String key, String label, Kind kind, boolean required, List<String> choices) { }

    record Section(String name, String record, String path, List<Field> fields,
                   String correctionType, String correctionKey) {
        boolean supportsEdit() {
            return !"village-names".equals(path);
        }
    }

    static final List<Field> VILLAGE = List.of(
            required("currentNameAr", "Arabic name"), text("currentNameEn", "English name"),
            required("governorate", "Governorate"), text("administrativeAffiliation", "Administrative affiliation"),
            multiline("meaningOrOrigin", "Name meaning or origin"), decimal("latitude", "Latitude"),
            decimal("longitude", "Longitude"), number("elevation", "Elevation (m)", false),
            decimal("landArea", "Land area"), multiline("locationDescription", "Location description"),
            multiline("nearbyLocations", "Nearby locations"), multiline("historicalOverview", "Historical overview"),
            multiline("culturalCharacteristics", "Cultural characteristics"));

    static final List<Section> SECTIONS = List.of(
            new Section("Historical names", "historical name", "village-names", List.of(
                    required("name", "Name"), choice("language", "Language", "", "AR", "EN"),
                    choice("nameType", "Type", "", "FORMER", "ALTERNATIVE", "TRANSLITERATION"),
                    multiline("historicalContext", "Historical context")), null, null),
            new Section("Population", "population record", "population-records", List.of(
                    number("referenceYear", "Reference year", true), number("populationValue", "Population count", true),
                    required("sourceInformation", "Source")), "POPULATION_COUNT", "populationValue"),
            new Section("Historical events", "historical event", "historical-events", List.of(
                    required("title", "Title"), number("eventYear", "Event year", false), text("period", "Period"),
                    multiline("description", "Description"), text("sourceReference", "Source")), "EVENT_YEAR", "eventYear"),
            new Section("Landmarks", "landmark", "landmarks", List.of(
                    required("name", "Name"), required("category", "Category"), multiline("description", "Description"),
                    decimal("latitude", "Latitude"), decimal("longitude", "Longitude"), text("sourceReference", "Source")), null, null),
            new Section("Economy", "economic activity", "economy-items", List.of(
                    required("name", "Name"), required("category", "Category"), multiline("description", "Description")), null, null),
            new Section("Public facilities", "public facility", "public-facilities", List.of(
                    required("name", "Name"), required("facilityType", "Facility type"),
                    multiline("description", "Description")), null, null));

    private DesktopFields() { }

    static Field text(String key, String label) {
        return field(key, label, Kind.TEXT, false);
    }

    static Field required(String key, String label) {
        return field(key, label, Kind.TEXT, true);
    }

    static Field multiline(String key, String label) {
        return field(key, label, Kind.MULTILINE, false);
    }

    static Field number(String key, String label, boolean required) {
        return field(key, label, Kind.INTEGER, required);
    }

    static Field password(String key, String label) {
        return field(key, label, Kind.PASSWORD, true);
    }

    private static Field decimal(String key, String label) {
        return field(key, label, Kind.DECIMAL, false);
    }

    private static Field choice(String key, String label, String... values) {
        return new Field(key, label, Kind.CHOICE, false, List.of(values));
    }

    private static Field field(String key, String label, Kind kind, boolean required) {
        return new Field(key, label, kind, required, List.of());
    }
}
