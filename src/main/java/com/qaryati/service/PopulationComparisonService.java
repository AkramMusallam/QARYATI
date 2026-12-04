package com.qaryati.service;

import com.qaryati.dto.PopulationComparisonDto;
import com.qaryati.dto.PopulationComparisonDto.Change;
import com.qaryati.dto.PopulationComparisonDto.Growth;
import com.qaryati.dto.PopulationComparisonDto.Reading;
import com.qaryati.dto.PopulationComparisonDto.Year;
import com.qaryati.dto.PopulationRecordResponseDto;
import com.qaryati.dto.VillageResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PopulationComparisonService {
    private final VillageService villages;
    private final PopulationRecordService populations;

    @Transactional(readOnly = true)
    public PopulationComparisonDto compare(long firstId, long secondId) {
        if (firstId <= 0 || secondId <= 0 || firstId == secondId) {
            throw new IllegalArgumentException("Choose two different villages");
        }
        PopulationComparisonDto.Village first = villageSummary(villages.getVillageById(firstId));
        PopulationComparisonDto.Village second = villageSummary(villages.getVillageById(secondId));
        Map<Integer, Reading> firstReadings = readings(firstId);
        Map<Integer, Reading> secondReadings = readings(secondId);
        TreeSet<Integer> years = new TreeSet<>(firstReadings.keySet());
        years.addAll(secondReadings.keySet());
        List<Year> series = years.stream()
                .map(year -> new Year(year, firstReadings.get(year), secondReadings.get(year))).toList();
        List<Year> shared = series.stream().filter(year -> year.first() != null && year.second() != null).toList();
        return new PopulationComparisonDto(first, second, series, shared.size() < 2 ? null : growth(shared));
    }

    private PopulationComparisonDto.Village villageSummary(VillageResponseDto village) {
        return new PopulationComparisonDto.Village(village.getId(), village.getCurrentNameAr(), village.getCurrentNameEn());
    }

    private Map<Integer, Reading> readings(long villageId) {
        return populations.getRecordsByVillageId(villageId).stream()
                .collect(Collectors.toMap(PopulationRecordResponseDto::getReferenceYear,
                        record -> new Reading(record.getPopulationValue(), record.getSourceInformation())));
    }

    private Growth growth(List<Year> shared) {
        Year start = shared.getFirst();
        Year end = shared.getLast();
        return new Growth(start.year(), end.year(), change(start.first(), end.first()), change(start.second(), end.second()));
    }

    private Change change(Reading start, Reading end) {
        long difference = (long) end.population() - start.population();
        BigDecimal percent = start.population() == 0 ? null : BigDecimal.valueOf(difference * 100)
                .divide(BigDecimal.valueOf(start.population()), 2, RoundingMode.HALF_UP);
        return new Change(difference, percent);
    }
}
