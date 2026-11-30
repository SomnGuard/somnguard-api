package com.somnguard.device_management.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.somnguard.device_management.adapter.out.persistence.entity.DeviceAssignmentEntity;
import com.somnguard.device_management.adapter.out.persistence.entity.DeviceEntity;
import com.somnguard.device_management.adapter.out.persistence.repository.DeviceAssignmentRepository;
import com.somnguard.device_management.adapter.out.persistence.repository.DeviceConfigRepository;
import com.somnguard.device_management.adapter.out.persistence.repository.DeviceRepository;
import com.somnguard.device_management.adapter.out.persistence.repository.DeviceStatusAuditRepository;
import com.somnguard.device_management.adapter.out.persistence.repository.ProvisioningAuditRepository;
import com.somnguard.device_management.adapter.out.persistence.repository.ProvisioningTokenRepository;
import com.somnguard.device_management.application.service.DeviceApiKeyService;
import com.somnguard.device_management.domain.exception.DeviceConflictException;
import com.somnguard.device_management.domain.exception.DeviceForbiddenException;
import com.somnguard.device_management.domain.exception.DeviceNotFoundException;
import com.somnguard.device_management.domain.exception.InvalidDeviceCredentialsException;
import com.somnguard.device_management.domain.exception.InvalidStatusTransitionException;
import com.somnguard.device_management.domain.model.DeviceStatus;
import com.somnguard.security.adapter.out.persistence.entity.UserEntity;
import com.somnguard.security.adapter.out.persistence.repository.UserRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class DeviceServiceCoverageTest {

    @Mock DeviceRepository deviceRepository;
    @Mock DeviceAssignmentRepository assignmentRepository;
    @Mock DeviceStatusAuditRepository auditRepository;
    @Mock ProvisioningTokenRepository tokenRepository;
    @Mock ProvisioningAuditRepository provisioningAuditRepository;
    @Mock DeviceConfigRepository deviceConfigRepository;
    @Mock UserRepository userRepository;
    @Mock ApplicationEventPublisher events;

    DeviceApiKeyService apiKeyService;
    DeviceService service;

    @BeforeEach
    void setUp() {
        apiKeyService = new DeviceApiKeyService();
        service = new DeviceService(deviceRepository, assignmentRepository, auditRepository,
                tokenRepository, provisioningAuditRepository, deviceConfigRepository, apiKeyService,
                userRepository, events);
    }

    @Test
    void createTrimsInputsAndPersistsDeviceAndDefaultConfig() {
        when(deviceRepository.findBySerialNumberAndDeletedAtIsNull("SN-CREATE"))
                .thenReturn(Optional.empty());
        when(deviceConfigRepository.findByDeviceIdAndDeletedAtIsNull(any(UUID.class)))
                .thenReturn(Optional.empty());

        var created = service.create(" SN-CREATE ", " 1.2.3 ", UUID.randomUUID());

        assertEquals("SN-CREATE", created.device().getSerialNumber());
        assertEquals("1.2.3", created.device().getFirmwareVersion());
        assertEquals(DeviceStatus.DEVICE_REGISTERED.code(), created.device().getStatus());
        assertTrue(created.device().getIsActive());
        assertNotNull(created.plainKey());
        assertNotNull(created.plainClaimCode());
        verify(deviceRepository).save(created.device());
        verify(deviceConfigRepository).save(any());
    }

    @Test
    void createRejectsMissingFieldsAndDuplicateSerial() {
        assertThrows(IllegalArgumentException.class, () -> service.create("  ", "1.0", null));
        assertThrows(IllegalArgumentException.class, () -> service.create("SN-X", " ", null));
        when(deviceRepository.findBySerialNumberAndDeletedAtIsNull("SN-X"))
                .thenReturn(Optional.of(device(UUID.randomUUID(), DeviceStatus.DEVICE_REGISTERED)));
        assertThrows(DeviceConflictException.class, () -> service.create("SN-X", "1.0", null));
    }

    @Test
    void listReturnsEmptyForUserWithoutAssignmentsAndForEmptyDateMatches() {
        UUID userId = UUID.randomUUID();
        when(assignmentRepository.findByUserIdAndUnassignedAtIsNullAndDeletedAtIsNull(userId))
                .thenReturn(List.of());
        var own = service.list(null, null, null, userId, false, 0, 200);
        assertTrue(own.data().isEmpty());
        assertEquals(1, own.pagination().page());
        assertEquals(100, own.pagination().pageSize());
        assertEquals(0, own.pagination().totalItems());

        when(assignmentRepository.findByAssignedAtBetween(any(OffsetDateTime.class), any(OffsetDateTime.class)))
                .thenReturn(List.of());
        var dateFiltered = service.list(null, OffsetDateTime.now(), null, null, true, 1, 10);
        assertTrue(dateFiltered.data().isEmpty());
        assertEquals(0, dateFiltered.pagination().totalPages());
    }

    @Test
    void listUsesAdminStatusAndDateFilters() {
        UUID id = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ACTIVE);
        var page = new PageImpl<>(List.of(entity), PageRequest.of(0, 10), 1);
        UUID userId = UUID.randomUUID();
        var assignment = assignment(id, userId);
        when(assignmentRepository.findByUserIdAndAssignedAtBetween(eq(userId),
                any(OffsetDateTime.class), any(OffsetDateTime.class))).thenReturn(List.of(assignment));
        when(deviceRepository.findByIdInAndStatusAndDeletedAtIsNull(anyList(),
                eq(DeviceStatus.DEVICE_ACTIVE.code()), any(Pageable.class))).thenReturn(page);

        var result = service.list(" device_active ", OffsetDateTime.now(), null, userId, false, 1, 10);

        assertEquals(1, result.data().size());
        assertEquals(id, result.data().get(0).id());
        assertEquals(1, result.pagination().totalItems());
    }

    @Test
    void listUsesUserAssignmentsWithoutDatesAndRejectsUnknownStatus() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(assignmentRepository.findByUserIdAndUnassignedAtIsNullAndDeletedAtIsNull(userId))
                .thenReturn(List.of(assignment(id, userId)));
        when(deviceRepository.findByIdInAndDeletedAtIsNull(anyList(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(device(id, DeviceStatus.DEVICE_REGISTERED))));

        assertEquals(1, service.list(null, null, null, userId, false, 1, 10).data().size());
        assertThrows(IllegalArgumentException.class,
                () -> service.list("unknown", null, null, null, true, 1, 10));
    }

    @Test
    void updateChangesFirmwareAndStatusButDoesNotSaveNoOp() {
        UUID id = UUID.randomUUID();
        UUID caller = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ASSIGNED);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));

        var updated = service.update(id, " 2.0 ", DeviceStatus.DEVICE_ACTIVE.code(), caller);
        assertEquals("2.0", updated.firmwareVersion());
        assertEquals(DeviceStatus.DEVICE_ACTIVE.code(), updated.status());
        verify(deviceRepository).save(entity);

        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));
        service.update(id, null, DeviceStatus.DEVICE_ACTIVE.code(), caller);
        verify(deviceRepository).save(entity);
    }

    @Test
    void updateRejectsUnknownAndDedicatedUnassignTransitions() {
        UUID id = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ASSIGNED);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));

        assertThrows(IllegalArgumentException.class, () -> service.update(id, null, "bad-state", UUID.randomUUID()));
        assertThrows(InvalidStatusTransitionException.class, () -> service.update(id, null,
                DeviceStatus.DEVICE_REGISTERED.code(), UUID.randomUUID()));
        assertThrows(DeviceNotFoundException.class, () -> service.get(UUID.randomUUID()));
    }

    @Test
    void updateRetirementClosesActiveAssignment() {
        UUID id = UUID.randomUUID();
        UUID caller = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ACTIVE);
        DeviceAssignmentEntity active = assignment(id, UUID.randomUUID());
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.of(active));

        var retired = service.update(id, null, DeviceStatus.DEVICE_RETIRED.code(), caller);

        assertEquals(DeviceStatus.DEVICE_RETIRED.code(), retired.status());
        assertNotNull(active.getUnassignedAt());
        assertFalse(active.getIsActive());
        verify(assignmentRepository).save(active);
    }

    @Test
    void assignCreatesOwnerAssignmentAndRejectsCrossAccountRequest() {
        UUID deviceId = UUID.randomUUID();
        UUID caller = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        DeviceEntity entity = device(deviceId, DeviceStatus.DEVICE_REGISTERED);
        DeviceAssignmentEntity createdAssignment = assignment(deviceId, caller);
        when(deviceRepository.findByIdAndDeletedAtIsNull(deviceId)).thenReturn(Optional.of(entity));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(deviceId))
                .thenReturn(Optional.empty(), Optional.of(createdAssignment));
        when(userRepository.findById(caller)).thenReturn(Optional.of(new UserEntity()));
        when(assignmentRepository.findByUserIdAndUnassignedAtIsNullAndDeletedAtIsNull(caller))
                .thenReturn(List.of());

        var assigned = service.assign(deviceId, null, caller, false);

        assertEquals(DeviceStatus.DEVICE_ASSIGNED.code(), assigned.status());
        assertEquals(caller, assigned.assignedUserId());
        entity.setStatus(DeviceStatus.DEVICE_REGISTERED.code());
        entity.setStatusCategory(DeviceStatus.DEVICE_REGISTERED.category());
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(deviceId))
                .thenReturn(Optional.empty());
        assertThrows(DeviceForbiddenException.class, () -> service.assign(deviceId, other, caller, false));
    }

    @Test
    void assignRejectsExistingAssignmentsAndUnavailableDevices() {
        UUID id = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        DeviceEntity registered = device(id, DeviceStatus.DEVICE_REGISTERED);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(registered));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.of(assignment(id, user)));
        assertThrows(DeviceConflictException.class, () -> service.assign(id, user, user, true));

        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.empty());
        when(userRepository.findById(user)).thenReturn(Optional.empty());
        assertThrows(DeviceNotFoundException.class, () -> service.assign(id, user, user, true));

        when(userRepository.findById(user)).thenReturn(Optional.of(new UserEntity()));
        when(assignmentRepository.findByUserIdAndUnassignedAtIsNullAndDeletedAtIsNull(user))
                .thenReturn(List.of(assignment(UUID.randomUUID(), user)));
        assertThrows(DeviceConflictException.class, () -> service.assign(id, user, user, true));
    }

    @Test
    void unassignReleasesOwnerAndRejectsDifferentOwner() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ASSIGNED);
        DeviceAssignmentEntity active = assignment(id, owner);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.of(active), Optional.empty());

        var released = service.unassign(id, owner, false);

        assertEquals(DeviceStatus.DEVICE_REGISTERED.code(), released.status());
        assertNull(entity.getClaimedAt());
        assertNotNull(active.getUnassignedAt());
        assertThrows(InvalidStatusTransitionException.class,
                () -> service.unassign(id, owner, false));
    }

    @Test
    void unassignRejectsNonOwnerAndMissingActiveAssignment() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ACTIVE);
        DeviceAssignmentEntity active = assignment(id, owner);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.of(active));
        assertThrows(DeviceForbiddenException.class, () -> service.unassign(id, UUID.randomUUID(), false));
        when(assignmentRepository.findByDeviceIdAndUnassignedAtIsNullAndDeletedAtIsNull(id))
                .thenReturn(Optional.empty());
        assertThrows(DeviceConflictException.class, () -> service.unassign(id, owner, true));
    }

    @Test
    void heartbeatActivatesAssignedDeviceAndValidatesCredentials() {
        UUID id = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ASSIGNED);
        String plainKey = apiKeyService.generatePlainKey();
        entity.setApiKeyHash(apiKeyService.hash(plainKey));
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));

        var response = service.heartbeat(id, id, plainKey, null, "192.168.1.1");

        assertEquals(DeviceStatus.DEVICE_ACTIVE.code(), response.status());
        assertEquals("192.168.1.1", response.lastSeenIp());
        assertNotNull(entity.getLastHeartbeatAt());
        assertThrows(InvalidDeviceCredentialsException.class,
                () -> service.heartbeat(id, UUID.randomUUID(), plainKey, null, null));
        assertThrows(InvalidDeviceCredentialsException.class,
                () -> service.heartbeat(id, id, "bad-key", null, null));
    }

    @Test
    void heartbeatRejectsMissingHeadersInactiveAndRegisteredDevices() {
        UUID id = UUID.randomUUID();
        assertThrows(InvalidDeviceCredentialsException.class,
                () -> service.heartbeat(id, null, null, null, null));
        DeviceEntity inactive = device(id, DeviceStatus.DEVICE_ASSIGNED);
        inactive.setIsActive(false);
        String key = apiKeyService.generatePlainKey();
        inactive.setApiKeyHash(apiKeyService.hash(key));
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(inactive));
        assertThrows(DeviceForbiddenException.class, () -> service.heartbeat(id, id, key, null, null));

        DeviceEntity unassigned = device(id, DeviceStatus.DEVICE_REGISTERED);
        unassigned.setApiKeyHash(apiKeyService.hash(key));
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(unassigned));
        assertThrows(DeviceForbiddenException.class, () -> service.heartbeat(id, id, key, null, null));
    }

    @Test
    void rotateKeyAndSweepOfflineRecordStateChanges() {
        UUID id = UUID.randomUUID();
        UUID caller = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ACTIVE);
        DeviceEntity stale = device(UUID.randomUUID(), DeviceStatus.DEVICE_ACTIVE);
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));
        when(deviceRepository.findByStatusAndLastHeartbeatAtBeforeAndDeletedAtIsNull(
                eq(DeviceStatus.DEVICE_ACTIVE.code()), any(OffsetDateTime.class))).thenReturn(List.of(stale));

        var rotated = service.rotateKey(id, caller);
        assertNotNull(rotated.plainKey());
        assertEquals(apiKeyService.hash(rotated.plainKey()), entity.getApiKeyHash());
        assertEquals(1, service.sweepOffline());
        assertEquals(DeviceStatus.DEVICE_OFFLINE.code(), stale.getStatus());
        verify(deviceRepository).save(stale);
    }

    @Test
    void verifyDeviceKeyChecksPathHeadersAndActivity() {
        UUID id = UUID.randomUUID();
        DeviceEntity entity = device(id, DeviceStatus.DEVICE_ACTIVE);
        String key = apiKeyService.generatePlainKey();
        entity.setApiKeyHash(apiKeyService.hash(key));
        when(deviceRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(entity));

        service.verifyDeviceKey(id, id, key);

        assertThrows(InvalidDeviceCredentialsException.class, () -> service.verifyDeviceKey(id, null, key));
        assertThrows(InvalidDeviceCredentialsException.class,
                () -> service.verifyDeviceKey(id, UUID.randomUUID(), key));
        assertThrows(InvalidDeviceCredentialsException.class, () -> service.verifyDeviceKey(id, id, "bad-key"));
    }

    private DeviceEntity device(UUID id, DeviceStatus status) {
        DeviceEntity entity = new DeviceEntity();
        entity.setId(id);
        entity.setSerialNumber("SN-" + id.toString().substring(0, 8));
        entity.setFirmwareVersion("1.0.0");
        entity.setStatus(status.code());
        entity.setStatusCategory(status.category());
        entity.setClaimCode("CLAIM-1234");
        entity.setIsActive(true);
        entity.setCreatedAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        entity.setPendingConfigUpdate(false);
        return entity;
    }

    private DeviceAssignmentEntity assignment(UUID deviceId, UUID userId) {
        DeviceAssignmentEntity assignment = new DeviceAssignmentEntity();
        assignment.setId(UUID.randomUUID());
        assignment.setDeviceId(deviceId);
        assignment.setUserId(userId);
        assignment.setAssignedAt(OffsetDateTime.now());
        assignment.setIsActive(true);
        return assignment;
    }
}
