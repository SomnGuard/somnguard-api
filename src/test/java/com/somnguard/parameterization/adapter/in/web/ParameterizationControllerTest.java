package com.somnguard.parameterization.adapter.in.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.somnguard.parameterization.adapter.in.web.dto.EventCategoryPatchRequest;
import com.somnguard.parameterization.adapter.in.web.dto.EventCategoryRequest;
import com.somnguard.parameterization.adapter.in.web.dto.EventTypePatchRequest;
import com.somnguard.parameterization.adapter.in.web.dto.EventTypeRequest;
import com.somnguard.parameterization.adapter.in.web.dto.MediaTypePatchRequest;
import com.somnguard.parameterization.adapter.in.web.dto.MediaTypeRequest;
import com.somnguard.parameterization.adapter.in.web.dto.SeverityPatchRequest;
import com.somnguard.parameterization.adapter.in.web.dto.SeverityRequest;
import com.somnguard.parameterization.adapter.in.web.dto.SoundPatternPatchRequest;
import com.somnguard.parameterization.adapter.in.web.dto.SoundPatternRequest;
import com.somnguard.parameterization.adapter.out.persistence.entity.EventCategoryEntity;
import com.somnguard.parameterization.adapter.out.persistence.entity.EventTypeEntity;
import com.somnguard.parameterization.adapter.out.persistence.entity.MediaTypeEntity;
import com.somnguard.parameterization.adapter.out.persistence.entity.SeverityEntity;
import com.somnguard.parameterization.adapter.out.persistence.entity.SoundPatternEntity;
import com.somnguard.parameterization.adapter.out.persistence.repository.EventCategoryRepository;
import com.somnguard.parameterization.adapter.out.persistence.repository.EventTypeRepository;
import com.somnguard.parameterization.adapter.out.persistence.repository.MediaTypeRepository;
import com.somnguard.parameterization.adapter.out.persistence.repository.SeverityRepository;
import com.somnguard.parameterization.adapter.out.persistence.repository.SoundPatternRepository;
import com.somnguard.parameterization.application.usecase.GlobalConfigService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ParameterizationControllerTest {

    @Mock
    EventCategoryRepository eventCategoryRepository;
    @Mock
    EventTypeRepository eventTypeRepository;
    @Mock
    SeverityRepository severityRepository;
    @Mock
    SoundPatternRepository soundPatternRepository;
    @Mock
    MediaTypeRepository mediaTypeRepository;
    @Mock
    GlobalConfigService globalConfigService;

    ParameterizationController controller;

    @BeforeEach
    void setUp() {
        controller = new ParameterizationController(eventCategoryRepository, eventTypeRepository,
                severityRepository, soundPatternRepository, mediaTypeRepository, globalConfigService);
    }

    @Test
    void eventCategoryListGetAndMissingCases() {
        UUID id = UUID.randomUUID();
        EventCategoryEntity category = category(id);
        when(eventCategoryRepository.findByIsActiveTrueOrderBySortOrderAsc()).thenReturn(List.of(category));
        when(eventCategoryRepository.findById(id)).thenReturn(Optional.of(category));

        assertEquals(List.of(category), controller.listEventCategories());
        assertSame(category, controller.getEventCategoryById(id));
        assertThrows(IllegalArgumentException.class, () -> controller.getEventCategoryById(UUID.randomUUID()));
    }

    @Test
    void eventCategoryCreateUsesDefaultSortOrderAndRejectsDuplicate() {
        when(eventCategoryRepository.findByCodeAndIsActiveTrue("DRIVER")).thenReturn(Optional.empty());
        when(eventCategoryRepository.save(any(EventCategoryEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var created = controller.createEventCategory(new EventCategoryRequest("DRIVER", "Driver", null, null));

        assertEquals(201, created.getStatusCode().value());
        assertEquals(0, created.getBody().getSortOrder());
        assertTrue(created.getBody().getIsActive());
        assertNotNull(created.getBody().getId());
        assertThrows(IllegalStateException.class, () -> {
            when(eventCategoryRepository.findByCodeAndIsActiveTrue("DUPLICATE"))
                    .thenReturn(Optional.of(category(UUID.randomUUID())));
            controller.createEventCategory(new EventCategoryRequest("DUPLICATE", "Duplicate", null, 1));
        });
    }

    @Test
    void eventCategoryPatchUpdatesFieldsAndDeleteIsSoft() {
        UUID id = UUID.randomUUID();
        EventCategoryEntity category = category(id);
        when(eventCategoryRepository.findById(id)).thenReturn(Optional.of(category));
        when(eventCategoryRepository.findByCodeAndIsActiveTrue("DRIVER"))
                .thenReturn(Optional.of(category));
        when(eventCategoryRepository.save(any(EventCategoryEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var updated = controller.patchEventCategory(id,
                new EventCategoryPatchRequest("DRIVER", "Updated", "description", 7, true));

        assertEquals("Updated", updated.getName());
        assertEquals("description", updated.getDescription());
        assertEquals(7, updated.getSortOrder());
        assertTrue(updated.getIsActive());
        assertNotNull(updated.getUpdatedAt());

        var deleted = controller.deleteEventCategory(id);

        assertEquals(204, deleted.getStatusCode().value());
        assertFalse(category.getIsActive());
        assertThrows(IllegalArgumentException.class,
                () -> controller.deleteEventCategory(UUID.randomUUID()));
    }

    @Test
    void eventCategoryPatchRejectsAnotherRowsCode() {
        UUID id = UUID.randomUUID();
        EventCategoryEntity category = category(id);
        when(eventCategoryRepository.findById(id)).thenReturn(Optional.of(category));
        when(eventCategoryRepository.findByCodeAndIsActiveTrue("TAKEN"))
                .thenReturn(Optional.of(category(UUID.randomUUID())));

        assertThrows(IllegalStateException.class, () -> controller.patchEventCategory(id,
                new EventCategoryPatchRequest("TAKEN", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> controller.patchEventCategory(UUID.randomUUID(),
                new EventCategoryPatchRequest(null, null, null, null, null)));
    }

    @Test
    void eventTypeListGetAndRejectsDeletedRows() {
        UUID id = UUID.randomUUID();
        EventTypeEntity eventType = eventType(id);
        when(eventTypeRepository.findByDeletedAtIsNull()).thenReturn(List.of(eventType));
        when(eventTypeRepository.findById(id)).thenReturn(Optional.of(eventType));
        EventTypeEntity deleted = eventType(UUID.randomUUID());
        deleted.setDeletedAt(OffsetDateTime.now());
        when(eventTypeRepository.findById(deleted.getId())).thenReturn(Optional.of(deleted));

        assertEquals(List.of(eventType), controller.listEventTypes());
        assertSame(eventType, controller.getEventTypeById(id));
        assertThrows(IllegalArgumentException.class, () -> controller.getEventTypeById(deleted.getId()));
        assertThrows(IllegalArgumentException.class, () -> controller.getEventTypeById(UUID.randomUUID()));
    }

    @Test
    void eventTypeCreateSetsDefaultsAndBumpsConfig() {
        UUID categoryId = UUID.randomUUID();
        UUID severityId = UUID.randomUUID();
        UUID soundId = UUID.randomUUID();
        when(eventTypeRepository.findByCodeAndDeletedAtIsNull("EV-NEW")).thenReturn(Optional.empty());
        when(eventCategoryRepository.findById(categoryId)).thenReturn(Optional.of(category(categoryId)));
        when(severityRepository.findById(severityId)).thenReturn(Optional.of(new SeverityEntity()));
        when(soundPatternRepository.findById(soundId)).thenReturn(Optional.of(new SoundPatternEntity()));
        when(eventTypeRepository.save(any(EventTypeEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var created = controller.createEventType(new EventTypeRequest("EV-NEW", "New", categoryId,
                severityId, soundId, null, null, null));

        assertEquals(201, created.getStatusCode().value());
        assertEquals(Map.of(), created.getBody().getThresholdConfig());
        assertEquals("DRAFT", created.getBody().getStatus());
        assertEquals("PENDING", created.getBody().getStatusCategory());
        assertEquals(1, created.getBody().getVersion());
        verify(globalConfigService).bump(AuditSupport.SYSTEM_USER_ID);
    }

    @Test
    void eventTypeCreateRejectsDuplicateAndMissingReferences() {
        UUID categoryId = UUID.randomUUID();
        UUID severityId = UUID.randomUUID();
        UUID soundId = UUID.randomUUID();
        EventTypeRequest request = new EventTypeRequest("EV-X", "Event", categoryId, severityId, soundId,
                null, "ACTIVE", "READY");
        when(eventTypeRepository.findByCodeAndDeletedAtIsNull("EV-X"))
                .thenReturn(Optional.of(eventType(UUID.randomUUID())));
        assertThrows(IllegalStateException.class, () -> controller.createEventType(request));

        when(eventTypeRepository.findByCodeAndDeletedAtIsNull("EV-X")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> controller.createEventType(request));
        when(eventCategoryRepository.findById(categoryId)).thenReturn(Optional.of(category(categoryId)));
        assertThrows(IllegalArgumentException.class, () -> controller.createEventType(request));
        when(severityRepository.findById(severityId)).thenReturn(Optional.of(new SeverityEntity()));
        assertThrows(IllegalArgumentException.class, () -> controller.createEventType(request));
    }

    @Test
    void eventTypePatchUpdatesReferencesVersionAndRejectsInvalidRows() {
        UUID id = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID severityId = UUID.randomUUID();
        UUID soundId = UUID.randomUUID();
        EventTypeEntity eventType = eventType(id);
        when(eventTypeRepository.findById(id)).thenReturn(Optional.of(eventType));
        when(eventTypeRepository.findByCodeAndDeletedAtIsNull("EV-UPDATED"))
                .thenReturn(Optional.of(eventType));
        when(eventCategoryRepository.findById(categoryId)).thenReturn(Optional.of(category(categoryId)));
        when(severityRepository.findById(severityId)).thenReturn(Optional.of(new SeverityEntity()));
        when(soundPatternRepository.findById(soundId)).thenReturn(Optional.of(new SoundPatternEntity()));
        when(eventTypeRepository.save(any(EventTypeEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EventTypeEntity updated = controller.patchEventType(id, new EventTypePatchRequest("EV-UPDATED", "Updated",
                categoryId, severityId, soundId, Map.of("limit", 2), "ACTIVE", "READY", false));

        assertEquals("Updated", updated.getName());
        assertEquals(categoryId, updated.getEventCategoryId());
        assertEquals(severityId, updated.getDefaultSeverityId());
        assertEquals(soundId, updated.getDefaultSoundPatternId());
        assertEquals(Map.of("limit", 2), updated.getThresholdConfig());
        assertEquals("ACTIVE", updated.getStatus());
        assertEquals("READY", updated.getStatusCategory());
        assertFalse(updated.getIsActive());
        assertEquals(2, updated.getVersion());

        EventTypeEntity deleted = eventType(UUID.randomUUID());
        deleted.setDeletedAt(OffsetDateTime.now());
        when(eventTypeRepository.findById(deleted.getId())).thenReturn(Optional.of(deleted));
        assertThrows(IllegalArgumentException.class, () -> controller.patchEventType(deleted.getId(),
                new EventTypePatchRequest(null, null, null, null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> controller.patchEventType(UUID.randomUUID(),
                new EventTypePatchRequest(null, null, null, null, null, null, null, null, null)));
    }

    @Test
    void eventTypeDeleteIsSoftAndMissingRowsFail() {
        UUID id = UUID.randomUUID();
        EventTypeEntity eventType = eventType(id);
        when(eventTypeRepository.findById(id)).thenReturn(Optional.of(eventType));
        when(eventTypeRepository.save(any(EventTypeEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var deleted = controller.deleteEventType(id);

        assertEquals(204, deleted.getStatusCode().value());
        assertFalse(eventType.getIsActive());
        assertNotNull(eventType.getDeletedAt());
        verify(globalConfigService).bump(AuditSupport.SYSTEM_USER_ID);
        assertThrows(IllegalArgumentException.class, () -> controller.deleteEventType(UUID.randomUUID()));
    }

    @Test
    void severityListGetCreatePatchAndDelete() {
        UUID id = UUID.randomUUID();
        SeverityEntity severity = severity(id);
        when(severityRepository.findByIsActiveTrueOrderByPriorityAsc()).thenReturn(List.of(severity));
        when(severityRepository.findById(id)).thenReturn(Optional.of(severity));
        when(severityRepository.findByCodeAndIsActiveTrue("HIGH"))
                .thenReturn(Optional.empty(), Optional.of(severity));
        when(severityRepository.save(any(SeverityEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertEquals(List.of(severity), controller.listSeverities());
        assertSame(severity, controller.getSeverityById(id));
        assertThrows(IllegalArgumentException.class, () -> controller.getSeverityById(UUID.randomUUID()));
        var created = controller.createSeverity(new SeverityRequest("HIGH", "High", null));
        assertEquals(Short.valueOf((short) 1), created.getBody().getPriority());
        var updated = controller.patchSeverity(id, new SeverityPatchRequest("HIGH", "Critical", (short) 3, false));
        assertEquals("Critical", updated.getName());
        assertEquals(Short.valueOf((short) 3), updated.getPriority());
        assertFalse(updated.getIsActive());
        assertEquals(204, controller.deleteSeverity(id).getStatusCode().value());
        assertFalse(severity.getIsActive());
    }

    @Test
    void severityRejectsDuplicateCreateAndPatchCode() {
        SeverityEntity existing = severity(UUID.randomUUID());
        when(severityRepository.findByCodeAndIsActiveTrue("HIGH")).thenReturn(Optional.of(existing));
        assertThrows(IllegalStateException.class,
                () -> controller.createSeverity(new SeverityRequest("HIGH", "High", (short) 1)));
        UUID rowId = UUID.randomUUID();
        when(severityRepository.findById(rowId)).thenReturn(Optional.of(severity(rowId)));
        when(severityRepository.findByCodeAndIsActiveTrue("TAKEN")).thenReturn(Optional.of(existing));
        assertThrows(IllegalStateException.class, () -> controller.patchSeverity(rowId,
                new SeverityPatchRequest("TAKEN", null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> controller.deleteSeverity(UUID.randomUUID()));
    }

    @Test
    void soundPatternListGetCreatePatchAndDelete() {
        UUID id = UUID.randomUUID();
        SoundPatternEntity pattern = soundPattern(id);
        when(soundPatternRepository.findByIsActiveTrue()).thenReturn(List.of(pattern));
        when(soundPatternRepository.findById(id)).thenReturn(Optional.of(pattern));
        when(soundPatternRepository.findByCodeAndIsActiveTrue("NEW")).thenReturn(Optional.empty());
        when(soundPatternRepository.findByCodeAndIsActiveTrue("BEEP")).thenReturn(Optional.of(pattern));
        when(soundPatternRepository.save(any(SoundPatternEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertEquals(List.of(pattern), controller.listSoundPatterns());
        assertSame(pattern, controller.getSoundPatternById(id));
        assertThrows(IllegalArgumentException.class, () -> controller.getSoundPatternById(UUID.randomUUID()));
        var created = controller.createSoundPattern(new SoundPatternRequest("NEW", "New", 800, 500,
                null, null, null));
        assertEquals((short) 1, created.getBody().getRepetitions());
        assertEquals("beep", created.getBody().getPatternType());
        var updated = controller.patchSoundPattern(id, new SoundPatternPatchRequest("BEEP", "Updated", 900,
                700, (short) 2, "intermittent", 100, false));
        assertEquals("Updated", updated.getDescription());
        assertEquals(900, updated.getFrequencyHz());
        assertEquals(700, updated.getDurationMs());
        assertEquals((short) 2, updated.getRepetitions());
        assertEquals("intermittent", updated.getPatternType());
        assertEquals(100, updated.getIntervalMs());
        assertFalse(updated.getIsActive());
        assertEquals(204, controller.deleteSoundPattern(id).getStatusCode().value());
        assertFalse(pattern.getIsActive());
        verify(globalConfigService, org.mockito.Mockito.times(3)).bump(AuditSupport.SYSTEM_USER_ID);
    }

    @Test
    void soundPatternRejectsDuplicateAndMissingRows() {
        SoundPatternEntity existing = soundPattern(UUID.randomUUID());
        when(soundPatternRepository.findByCodeAndIsActiveTrue("BEEP")).thenReturn(Optional.of(existing));
        assertThrows(IllegalStateException.class, () -> controller.createSoundPattern(
                new SoundPatternRequest("BEEP", "Duplicate", 800, 500, null, null, null)));
        when(soundPatternRepository.findById(existing.getId())).thenReturn(Optional.of(soundPattern(existing.getId())));
        when(soundPatternRepository.findByCodeAndIsActiveTrue("TAKEN"))
                .thenReturn(Optional.of(soundPattern(UUID.randomUUID())));
        assertThrows(IllegalStateException.class, () -> controller.patchSoundPattern(existing.getId(),
                new SoundPatternPatchRequest("TAKEN", null, null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> controller.deleteSoundPattern(UUID.randomUUID()));
    }

    @Test
    void mediaTypeListGetCreatePatchAndDelete() {
        UUID id = UUID.randomUUID();
        MediaTypeEntity media = mediaType(id);
        when(mediaTypeRepository.findByIsActiveTrue()).thenReturn(List.of(media));
        when(mediaTypeRepository.findById(id)).thenReturn(Optional.of(media));
        when(mediaTypeRepository.findByCodeAndIsActiveTrue("NEW")).thenReturn(Optional.empty());
        when(mediaTypeRepository.findByCodeAndIsActiveTrue("IMAGE")).thenReturn(Optional.of(media));
        when(mediaTypeRepository.save(any(MediaTypeEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertEquals(List.of(media), controller.listMediaTypes());
        assertSame(media, controller.getMediaTypeById(id));
        assertThrows(IllegalArgumentException.class, () -> controller.getMediaTypeById(UUID.randomUUID()));
        var created = controller.createMediaType(new MediaTypeRequest("NEW", "New", "image/png", null));
        assertEquals(10, created.getBody().getMaxSizeMb());
        var updated = controller.patchMediaType(id, new MediaTypePatchRequest("IMAGE", "Photo", "image/jpeg",
                30, false));
        assertEquals("Photo", updated.getName());
        assertEquals("image/jpeg", updated.getMimeType());
        assertEquals(30, updated.getMaxSizeMb());
        assertFalse(updated.getIsActive());
        assertEquals(204, controller.deleteMediaType(id).getStatusCode().value());
        assertFalse(media.getIsActive());
    }

    @Test
    void mediaTypeRejectsDuplicateAndMissingRows() {
        MediaTypeEntity existing = mediaType(UUID.randomUUID());
        when(mediaTypeRepository.findByCodeAndIsActiveTrue("IMAGE")).thenReturn(Optional.of(existing));
        assertThrows(IllegalStateException.class, () -> controller.createMediaType(
                new MediaTypeRequest("IMAGE", "Duplicate", "image/png", 10)));
        when(mediaTypeRepository.findById(existing.getId())).thenReturn(Optional.of(mediaType(existing.getId())));
        when(mediaTypeRepository.findByCodeAndIsActiveTrue("TAKEN"))
                .thenReturn(Optional.of(mediaType(UUID.randomUUID())));
        assertThrows(IllegalStateException.class, () -> controller.patchMediaType(existing.getId(),
                new MediaTypePatchRequest("TAKEN", null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> controller.deleteMediaType(UUID.randomUUID()));
    }

    private EventCategoryEntity category(UUID id) {
        EventCategoryEntity entity = new EventCategoryEntity();
        entity.setId(id);
        entity.setCode("DRIVER");
        entity.setName("Driver");
        entity.setDescription("Driver event");
        entity.setSortOrder(1);
        entity.setIsActive(true);
        return entity;
    }

    private EventTypeEntity eventType(UUID id) {
        EventTypeEntity entity = new EventTypeEntity();
        entity.setId(id);
        entity.setCode("EV-TEST");
        entity.setName("Test event");
        entity.setEventCategoryId(UUID.randomUUID());
        entity.setDefaultSeverityId(UUID.randomUUID());
        entity.setDefaultSoundPatternId(UUID.randomUUID());
        entity.setThresholdConfig(Map.of());
        entity.setStatus("DRAFT");
        entity.setStatusCategory("PENDING");
        entity.setVersion(1);
        entity.setIsActive(true);
        return entity;
    }

    private SeverityEntity severity(UUID id) {
        SeverityEntity entity = new SeverityEntity();
        entity.setId(id);
        entity.setCode("HIGH");
        entity.setName("High");
        entity.setPriority((short) 1);
        entity.setIsActive(true);
        return entity;
    }

    private SoundPatternEntity soundPattern(UUID id) {
        SoundPatternEntity entity = new SoundPatternEntity();
        entity.setId(id);
        entity.setCode("BEEP");
        entity.setDescription("Beep");
        entity.setFrequencyHz(800);
        entity.setDurationMs(500);
        entity.setRepetitions((short) 1);
        entity.setPatternType("beep");
        entity.setIntervalMs(100);
        entity.setIsActive(true);
        return entity;
    }

    private MediaTypeEntity mediaType(UUID id) {
        MediaTypeEntity entity = new MediaTypeEntity();
        entity.setId(id);
        entity.setCode("IMAGE");
        entity.setName("Image");
        entity.setMimeType("image/png");
        entity.setMaxSizeMb(10);
        entity.setIsActive(true);
        return entity;
    }
}
