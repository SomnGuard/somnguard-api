package com.somnguard.telemetry_service.application.usecase;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * HU-API-008 AC-001 filters (FEA-TEL-QUERY).
 * {@code severity} accepts a catalog UUID or code
 * ({@code critical}, {@code CRITICA}, {@code INFO}, ...).
 */
public record EventQueryFilters(
        UUID deviceId,
        UUID eventTypeId,
        String severity,
        OffsetDateTime from,
        OffsetDateTime to
) {}
