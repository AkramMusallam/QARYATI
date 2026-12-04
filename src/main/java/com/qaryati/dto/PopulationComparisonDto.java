package com.qaryati.dto;

import java.math.BigDecimal;
import java.util.List;

public record PopulationComparisonDto(Village first, Village second, List<Year> years, Growth growth) {
    public record Village(long id, String nameAr, String nameEn) { }
    public record Reading(int population, String source) { }
    public record Year(int year, Reading first, Reading second) { }
    public record Growth(int fromYear, int toYear, Change first, Change second) { }
    public record Change(long populationChange, BigDecimal percentChange) { }
}
