package com.parrotalk.backend.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.dto.admin.reading.AdminReadingTestListRequestDto;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for native SQL generation and parameter binding in {@link AdminReadingRepository}.
 */
class AdminReadingRepositoryTest {

    private EntityManager entityManager;
    private AdminReadingRepository repository;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        repository = new AdminReadingRepository(new ObjectMapper());
        ReflectionTestUtils.setField(repository, "entityManager", entityManager);
    }

    @Test
    void bulkUpdateMetadataEmitsLiteralNullWithoutBindingNullParameters() {
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.executeUpdate()).thenReturn(2);

        int updated = repository.bulkUpdateMetadata(ids, true, null, true, null);

        assertThat(updated).isEqualTo(2);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("category = NULL")
                .contains("cefr_level = NULL")
                .contains("updated_at = CURRENT_TIMESTAMP")
                .doesNotContain(":category")
                .doesNotContain(":cefrLevel");

        verify(query, never()).setParameter(eq("category"), any());
        verify(query, never()).setParameter(eq("cefrLevel"), any());
        verify(query).setParameter("testIds", ids);
    }

    @Test
    void bulkUpdateMetadataBindsNonNullCategoryAndCefrLevel() {
        List<UUID> ids = List.of(UUID.randomUUID());
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.executeUpdate()).thenReturn(1);

        int updated = repository.bulkUpdateMetadata(ids, true, "Cambridge 18", true, "C1");

        assertThat(updated).isEqualTo(1);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("category = :category")
                .contains("cefr_level = :cefrLevel");

        verify(query).setParameter("category", "Cambridge 18");
        verify(query).setParameter("cefrLevel", "C1");
        verify(query).setParameter("testIds", ids);
    }

    @Test
    void findAdminTestSummariesUsesTrimmedCategoryFilter() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setFirstResult(anyInt())).thenReturn(query);
        when(query.setMaxResults(anyInt())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        AdminReadingTestListRequestDto req = AdminReadingTestListRequestDto.builder()
                .category("  Cambridge 18  ")
                .page(0)
                .size(15)
                .build();

        repository.findAdminTestSummaries(req);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue()).contains("TRIM(t.category) = :category");
        verify(query).setParameter("category", "Cambridge 18");
    }
}
