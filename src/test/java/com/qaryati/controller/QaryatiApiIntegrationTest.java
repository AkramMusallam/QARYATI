package com.qaryati.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qaryati.dto.*;
import com.qaryati.entity.User;
import com.qaryati.repository.UserRepository;
import com.qaryati.service.Coordinates;
import com.qaryati.service.GeolocationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QaryatiApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private GeolocationService geolocationService;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        if (userRepository.findByUsername("admin").isEmpty()) {
            User admin = new User();
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode("admin123"));
            admin.setRole(User.Role.ADMIN);
            userRepository.save(admin);
        }

        when(geolocationService.getCoordinates(anyString()))
                .thenReturn(Optional.of(new Coordinates(31.795, 35.196)));

        AuthRequestDto loginReq = new AuthRequestDto();
        loginReq.setUsername("admin");
        loginReq.setPassword("admin123");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        AuthResponseDto authResponse = objectMapper.readValue(
                loginResult.getResponse().getContentAsString(), AuthResponseDto.class);
        adminToken = authResponse.getToken();
    }

    @Test
    void correctionRequiresReviewAndRejectsAStaleApproval() throws Exception {
        long villageId = createFixture("/api/v1/villages", Map.of("currentNameAr", "Review fixture",
                "governorate", "Test", "latitude", 31.9, "longitude", 35.2));
        String events = "/api/v1/historical-events";
        long eventId = createFixture(events, Map.of("villageId", villageId, "title", "Archive entry", "eventYear", 1910));
        String corrections = "/api/v1/corrections";
        String evidence = "https://example.org/archive";
        String proposal = objectMapper.writeValueAsString(Map.of("field", "EVENT_YEAR", "targetId", eventId,
                "proposedValue", 1912, "evidenceUrl", evidence));

        mockMvc.perform(get(corrections + "/mine")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(corrections).contentType(MediaType.APPLICATION_JSON).content(proposal))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(corrections).with(user("contributor")).contentType(MediaType.APPLICATION_JSON)
                        .content(proposal.replace(evidence, "javascript:alert(1)")))
                .andExpect(status().isBadRequest());
        long correctionId = readId(mockMvc.perform(post(corrections).with(user("contributor"))
                        .contentType(MediaType.APPLICATION_JSON).content(proposal))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.previousValue").value(1910)).andReturn());
        String decision = corrections + "/" + correctionId + "/decision";
        String approve = "{\"decision\":\"APPROVE\"}";

        mockMvc.perform(get(events + "/village/" + villageId))
                .andExpect(jsonPath("$[0].eventYear").value(1910));
        mockMvc.perform(get(corrections + "/mine").with(user("someone-else")))
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get(corrections + "/review").with(user("contributor"))).andExpect(status().isForbidden());
        mockMvc.perform(put(events + "/" + eventId).with(user("contributor")).contentType(MediaType.APPLICATION_JSON)
                        .content(proposal))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(decision).with(user("contributor")).contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(decision).with(user("reviewer").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewedBy").value("reviewer"))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mockMvc.perform(get(events + "/village/" + villageId))
                .andExpect(jsonPath("$[0].eventYear").value(1912)).andExpect(jsonPath("$[0].sourceReference").value(evidence));
        mockMvc.perform(put(decision).with(user("reviewer").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isConflict());

        long populationId = addPopulation(villageId, 1920, 80);
        String countChange = objectMapper.writeValueAsString(Map.of("field", "POPULATION_COUNT", "targetId", populationId,
                "proposedValue", 85, "evidenceUrl", evidence));
        long firstProposal = readId(mockMvc.perform(post(corrections).with(user("contributor"))
                .contentType(MediaType.APPLICATION_JSON).content(countChange)).andExpect(status().isCreated()).andReturn());
        long secondProposal = readId(mockMvc.perform(post(corrections).with(user("contributor"))
                .contentType(MediaType.APPLICATION_JSON).content(countChange.replace("\"proposedValue\":85", "\"proposedValue\":90")))
                .andExpect(status().isCreated()).andReturn());
        mockMvc.perform(put(corrections + "/" + firstProposal + "/decision").with(user("reviewer").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(approve)).andExpect(status().isOk());
        String staleDecision = corrections + "/" + secondProposal + "/decision";
        mockMvc.perform(put(staleDecision).with(user("reviewer").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(approve)).andExpect(status().isConflict());
        mockMvc.perform(put(staleDecision).with(user("reviewer").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"REJECT\",\"note\":\"Newer correction applied\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        mockMvc.perform(get("/api/v1/population-records/village/" + villageId))
                .andExpect(jsonPath("$[0].populationValue").value(85)).andExpect(jsonPath("$[0].sourceInformation").value(evidence));
    }

    @Test
    void comparisonUsesSharedEndpointsAndRetainsGapsAndSources() throws Exception {
        long first = createFixture("/api/v1/villages", Map.of("currentNameAr", "Comparison fixture A", "governorate", "Test"));
        long second = createFixture("/api/v1/villages", Map.of("currentNameAr", "Comparison fixture B", "governorate", "Test"));
        addPopulation(first, 1920, 0);
        addPopulation(second, 1920, 100);
        addPopulation(first, 1930, 12);
        String path = "/api/v1/villages/population-comparison";
        mockMvc.perform(get(path).param("firstVillageId", Long.toString(first)).param("secondVillageId", Long.toString(second)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.growth").doesNotExist());

        addPopulation(first, 1940, 30);
        addPopulation(second, 1940, 150);
        mockMvc.perform(get(path).param("firstVillageId", Long.toString(first)).param("secondVillageId", Long.toString(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.years[0].first.source").value("Test census"))
                .andExpect(jsonPath("$.years[1].year").value(1930))
                .andExpect(jsonPath("$.years[1].second").doesNotExist())
                .andExpect(jsonPath("$.growth.fromYear").value(1920))
                .andExpect(jsonPath("$.growth.toYear").value(1940))
                .andExpect(jsonPath("$.growth.first.populationChange").value(30))
                .andExpect(jsonPath("$.growth.first.percentChange").doesNotExist())
                .andExpect(jsonPath("$.growth.second.percentChange").value(50.0));
        mockMvc.perform(get(path).param("firstVillageId", Long.toString(first)).param("secondVillageId", Long.toString(first)))
                .andExpect(status().isBadRequest());
    }

    private long addPopulation(long villageId, int year, int value) throws Exception {
        return createFixture("/api/v1/population-records", Map.of("villageId", villageId,
                "referenceYear", year, "populationValue", value, "sourceInformation", "Test census"));
    }

    private long createFixture(String path, Map<String, ?> fields) throws Exception {
        return readId(mockMvc.perform(post(path).with(user("reviewer").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(fields)))
                .andExpect(status().isCreated()).andReturn());
    }

    private long readId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    void fullLifecycle_villageAndKnowledgeEntitiesAndRawSqlAnalytics() throws Exception {
        VillageRequestDto villageReq = new VillageRequestDto();
        villageReq.setCurrentNameAr("دير ياسين");
        villageReq.setCurrentNameEn("Deir Yassin");
        villageReq.setGovernorate("القدس");
        villageReq.setHistoricalOverview("قرية فلسطينية تاريخية غربي القدس.");
        villageReq.setCulturalCharacteristics("اشتهرت بقلع الحجارة وزراعة الزيتون.");

        mockMvc.perform(post("/api/v1/villages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(villageReq)))
                .andExpect(status().isUnauthorized());

        MvcResult createResult = mockMvc.perform(post("/api/v1/villages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(villageReq)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.currentNameAr").value("دير ياسين"))
                .andExpect(jsonPath("$.createdBy").value("admin"))
                .andExpect(jsonPath("$.latitude").value(31.795))
                .andReturn();

        VillageResponseDto createdVillage = objectMapper.readValue(
                createResult.getResponse().getContentAsString(), VillageResponseDto.class);
        Long villageId = createdVillage.getId();

        PopulationRecordRequestDto popReq = new PopulationRecordRequestDto();
        popReq.setVillageId(villageId);
        popReq.setPopulationValue(610);
        popReq.setReferenceYear(1945);
        popReq.setSourceInformation("Village Statistics 1945");

        mockMvc.perform(post("/api/v1/population-records")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(popReq)))
                .andExpect(status().isCreated());

        LandmarkRequestDto landmarkReq = new LandmarkRequestDto();
        landmarkReq.setVillageId(villageId);
        landmarkReq.setName("عين البلد");
        landmarkReq.setCategory("SPRING");
        landmarkReq.setDescription("نبع مياه تاريخي في القرية");
        landmarkReq.setSourceReference("كي لا ننسى - وليد الخالدي");

        mockMvc.perform(post("/api/v1/landmarks")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(landmarkReq)))
                .andExpect(status().isCreated());

        HistoricalEventRequestDto eventReq = new HistoricalEventRequestDto();
        eventReq.setVillageId(villageId);
        eventReq.setTitle("توثيق القرية في الدفاتر العثمانية");
        eventReq.setEventYear(1596);
        eventReq.setPeriod("العهد العثماني");
        eventReq.setSourceReference("سجلات الضرائب العثمانية 1596");

        mockMvc.perform(post("/api/v1/historical-events")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(eventReq)))
                .andExpect(status().isCreated());

        EconomyItemRequestDto ecoReq = new EconomyItemRequestDto();
        ecoReq.setVillageId(villageId);
        ecoReq.setName("الحجر المقدسي وزيت الزيتون");
        ecoReq.setCategory("INDUSTRY");

        mockMvc.perform(post("/api/v1/economy-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ecoReq)))
                .andExpect(status().isCreated());

        PublicFacilityRequestDto facReq = new PublicFacilityRequestDto();
        facReq.setVillageId(villageId);
        facReq.setName("مدرسة القرية للبنين");
        facReq.setFacilityType("SCHOOL");

        mockMvc.perform(post("/api/v1/public-facilities")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(facReq)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/villages/" + villageId + "/analytics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.villageId").value(villageId))
                .andExpect(jsonPath("$.latestPopulation").value(610))
                .andExpect(jsonPath("$.latestPopulationYear").value(1945))
                .andExpect(jsonPath("$.landmarksCount").value(1))
                .andExpect(jsonPath("$.historicalEventsCount").value(1))
                .andExpect(jsonPath("$.economyItemsCount").value(1))
                .andExpect(jsonPath("$.publicFacilitiesCount").value(1));

        mockMvc.perform(get("/api/v1/villages/stats/governorates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())))
                .andExpect(jsonPath("$[*].governorate", hasItem("القدس")));
    }
}
