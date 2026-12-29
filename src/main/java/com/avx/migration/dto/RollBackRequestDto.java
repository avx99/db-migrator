package com.avx.migration.dto;

import lombok.Builder;

/**
 * @param from  version to roll back from (inclusive, usually the newest)
 * @param to    version to roll back to (inclusive)
 * @param force also roll back jobs that are not currently migrated
 */
@Builder
public record RollBackRequestDto(String from, String to, Boolean force) {
}
