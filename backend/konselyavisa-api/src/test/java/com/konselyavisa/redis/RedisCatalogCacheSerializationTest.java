package com.konselyavisa.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.konselyavisa.catalog.api.CountryResponse;
import com.konselyavisa.catalog.api.ProcedureResponse;
import com.konselyavisa.catalog.api.ProcedureVersionResponse;
import com.konselyavisa.catalog.domain.ProcedureCategory;
import com.konselyavisa.catalog.domain.ProcedureVersionStatus;
import com.konselyavisa.common.api.PageResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

class RedisCatalogCacheSerializationTest {

    @Test
    void catalogPageRoundTripKeepsProcedureRecords() {
        ObjectMapper cacheMapper = new ObjectMapper();
        cacheMapper.registerModule(new JavaTimeModule());
        cacheMapper.activateDefaultTyping(
                LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.EVERYTHING,
                JsonTypeInfo.As.PROPERTY);
        GenericJackson2JsonRedisSerializer serializer = new GenericJackson2JsonRedisSerializer(cacheMapper);

        CountryResponse france = new CountryResponse(
                UUID.fromString("a1111111-1111-1111-1111-111111111111"),
                "FR",
                Map.of("fr", "France"),
                true);
        CountryResponse guinea = new CountryResponse(
                UUID.fromString("a1111111-1111-1111-1111-111111111112"),
                "GW",
                Map.of("fr", "Guinée-Bissau"),
                true);
        ProcedureVersionResponse version = new ProcedureVersionResponse(
                UUID.fromString("b1111111-1111-1111-1111-111111111112"),
                1,
                ProcedureVersionStatus.PUBLISHED,
                Map.of("==", List.of(Map.of("var", "nationality"), "FR")),
                List.of(Map.of("code", "PASSPORT", "required", true)),
                Map.of("currency", "EUR", "amountMinor", 8500),
                5,
                true,
                Instant.parse("2026-09-18T20:45:14.656104Z"));
        ProcedureResponse procedure = new ProcedureResponse(
                UUID.fromString("b1111111-1111-1111-1111-111111111111"),
                "VISA_TOURISM_FR_GW",
                france,
                guinea,
                ProcedureCategory.VISA,
                Map.of("fr", "Visa touristique Guinée-Bissau"),
                Map.of("fr", "Visa court séjour"),
                true,
                1,
                List.of(version));
        PageResponse<ProcedureResponse> page = new PageResponse<>(List.of(procedure), 0, 50, 1, 1, true, true);

        byte[] cached = serializer.serialize(page);
        Object restored = serializer.deserialize(cached);

        assertThat(restored).isInstanceOf(PageResponse.class);
        @SuppressWarnings("unchecked")
        PageResponse<ProcedureResponse> restoredPage = (PageResponse<ProcedureResponse>) restored;
        assertThat(restoredPage.content()).hasSize(1);
        assertThat(restoredPage.content().getFirst().code()).isEqualTo("VISA_TOURISM_FR_GW");
        assertThat(restoredPage.content().getFirst().versions().getFirst().appointmentRequired()).isTrue();
        assertThat(restoredPage.content().getFirst().destinationCountry().isoCode()).isEqualTo("GW");
    }
}
