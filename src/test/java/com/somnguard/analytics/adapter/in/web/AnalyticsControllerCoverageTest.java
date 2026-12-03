package com.somnguard.analytics.adapter.in.web;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.somnguard.analytics.application.port.in.AnalyticsMetricsQuery;
import com.somnguard.analytics.application.port.in.AnalyticsReportQuery;
import com.somnguard.analytics.application.port.in.AnalyticsSummaryQuery;
import com.somnguard.analytics.application.port.in.AnalyticsTimelineQuery;
import com.somnguard.analytics.application.usecase.AnalyticsFilter;
import com.somnguard.platform.security.ApiKeyAuthenticationFilter;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class AnalyticsControllerCoverageTest {

    private static final UUID SYSTEM_ID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    @Mock AnalyticsTimelineQuery timelineQuery;
    @Mock AnalyticsMetricsQuery metricsQuery;
    @Mock AnalyticsSummaryQuery summaryQuery;
    @Mock AnalyticsReportQuery reportQuery;

    private AnalyticsController controller;

    @BeforeEach
    void setUp() {
        controller = new AnalyticsController(timelineQuery, metricsQuery, summaryQuery, reportQuery);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void readEndpointsForwardFiltersAndScopeToTheAuthenticatedUser() {
        UUID userId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        UUID eventTypeId = UUID.randomUUID();
        OffsetDateTime from = OffsetDateTime.parse("2026-01-02T03:04:05Z");
        OffsetDateTime to = OffsetDateTime.parse("2026-01-03T03:04:05Z");
        AnalyticsFilter filter = new AnalyticsFilter(deviceId, eventTypeId, "critical", from, to);
        authenticate(jwt(userId.toString(), List.of("analytics.read")));

        assertNull(controller.timeline(deviceId, eventTypeId, "critical", from, to, 2, 15));
        assertNull(controller.metrics(deviceId, eventTypeId, "critical", from, to));
        assertNull(controller.summary(deviceId, eventTypeId, "critical", from, to));
        assertNull(controller.reports(deviceId, eventTypeId, "critical", from, to));

        verify(timelineQuery).timeline(eq(filter), eq(userId), eq(false), eq(2), eq(15));
        verify(metricsQuery).metrics(eq(filter), eq(userId), eq(false));
        verify(summaryQuery).summary(eq(filter), eq(userId), eq(false));
        verify(reportQuery).report(eq(filter), eq(userId), eq(false));
    }

    @Test
    void adminFeatureUsesUnscopedQueries() {
        authenticate(jwt(UUID.randomUUID().toString(), List.of("device.write")));

        assertNull(controller.timeline(null, null, null, null, null, 1, 20));

        verify(timelineQuery).timeline(eq(new AnalyticsFilter(null, null, null, null, null)),
                eq(null), eq(true), eq(1), eq(20));
    }

    @Test
    void malformedJwtSubjectAndNonListFeaturesUseSafeDefaults() {
        authenticate(jwt("not-a-uuid", "analytics.read"));

        assertNull(controller.summary(null, null, null, null, null));

        verify(summaryQuery).summary(eq(new AnalyticsFilter(null, null, null, null, null)),
                eq(SYSTEM_ID), eq(false));
    }

    @Test
    void deviceApiKeyUsesSystemScopeEvenWhenItHasAnAdminAuthority() {
        UUID deviceId = UUID.randomUUID();
        var authentication = new UsernamePasswordAuthenticationToken(
                new ApiKeyAuthenticationFilter.DevicePrincipal(deviceId),
                "device-key",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        authenticate(authentication);

        assertNull(controller.metrics(null, null, null, null, null));

        verify(metricsQuery).metrics(eq(new AnalyticsFilter(null, null, null, null, null)),
                eq(SYSTEM_ID), eq(true));
    }

    @Test
    void unauthenticatedContextFallsBackToSystemScope() {
        assertNull(controller.reports(null, null, null, null, null));

        verify(reportQuery).report(eq(new AnalyticsFilter(null, null, null, null, null)),
                eq(SYSTEM_ID), eq(false));
    }

    private JwtAuthenticationToken jwt(String subject, Object features) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(subject)
                .claim("features", features)
                .build();
        return new JwtAuthenticationToken(jwt);
    }

    private void authenticate(org.springframework.security.core.Authentication authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
