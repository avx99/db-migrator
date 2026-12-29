package com.avx.migration.dto;

import lombok.Builder;

/**
 * @param from  lower version (inclusive)
 * @param to    upper version (inclusive)
 * @param force re-run jobs that are already migrated
 */
@Builder
public record MigrationRequestDto(String from, String to, Boolean force) {
}
