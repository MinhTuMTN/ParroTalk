package com.parrotalk.backend.dto.admin.reading;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Request payload for performing a bulk administrative action on multiple reading tests.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingBulkActionRequestDto {

    /** Supported bulk administrative actions */
    public enum Action {
        SET_PUBLIC,
        SET_PRIVATE,
        SET_READY,
        UPDATE_METADATA,
        DELETE
    }

    /** Target reading test IDs */
    @NotEmpty(message = "At least one reading test ID is required.")
    @Size(max = 200, message = "Cannot process more than 200 tests at once.")
    private List<UUID> testIds;

    /** Bulk action to execute */
    @NotNull(message = "Bulk action is required.")
    private Action action;

    /** Optional category to apply when action is UPDATE_METADATA */
    @Size(max = 120, message = "Category must not exceed 120 characters.")
    private String category;

    /** Optional CEFR level to apply when action is UPDATE_METADATA */
    @Size(max = 16, message = "CEFR level must not exceed 16 characters.")
    private String cefrLevel;
}
