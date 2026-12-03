package org.traccar.api.resource;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.traccar.api.BaseResource;
import org.traccar.api.security.PermissionsService;
import org.traccar.api.security.UserPrincipal;
import org.traccar.helper.LogAction;
import org.traccar.model.Geofence;
import org.traccar.model.Permission;
import org.traccar.model.User;
import org.traccar.session.cache.CacheManager;
import org.traccar.storage.Storage;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class PermissionsResourceTest {

    private static final long ADMIN_ID = 1;
    private static final long USER_ID = 3;

    private Storage storage;
    private CacheManager cacheManager;
    private LogAction actionLogger;
    private PermissionsResource resource;

    private static void inject(Object target, Class<?> owner, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static LinkedHashMap<String, Long> userGeofence(long userId, long geofenceId) {
        LinkedHashMap<String, Long> entity = new LinkedHashMap<>();
        entity.put("userId", userId);
        entity.put("geofenceId", geofenceId);
        return entity;
    }

    @BeforeEach
    public void setUp() throws Exception {
        storage = mock(Storage.class);
        cacheManager = mock(CacheManager.class);
        actionLogger = mock(LogAction.class);
        PermissionsService permissionsService = mock(PermissionsService.class);
        when(permissionsService.notAdmin(ADMIN_ID)).thenReturn(false);

        SecurityContext securityContext = mock(SecurityContext.class);
        when(securityContext.getUserPrincipal()).thenReturn(new UserPrincipal(ADMIN_ID, null));

        resource = new PermissionsResource();
        inject(resource, BaseResource.class, "storage", storage);
        inject(resource, BaseResource.class, "permissionsService", permissionsService);
        inject(resource, BaseResource.class, "securityContext", securityContext);
        inject(resource, PermissionsResource.class, "cacheManager", cacheManager);
        inject(resource, PermissionsResource.class, "actionLogger", actionLogger);
        inject(resource, PermissionsResource.class, "request", mock(HttpServletRequest.class));
    }

    @Test
    public void testBulkAddSkipsExistingAndRepeatedLinks() throws Exception {
        when(storage.getPermissions(User.class, USER_ID, Geofence.class, 0))
                .thenReturn(List.of(new Permission(User.class, USER_ID, Geofence.class, 10)));

        resource.add(List.of(
                userGeofence(USER_ID, 10),
                userGeofence(USER_ID, 11),
                userGeofence(USER_ID, 11),
                userGeofence(USER_ID, 12)));

        ArgumentCaptor<Permission> added = ArgumentCaptor.forClass(Permission.class);
        verify(storage, times(2)).addPermission(added.capture());
        assertEquals(List.of(11L, 12L), added.getAllValues().stream().map(Permission::getPropertyId).toList());
        verify(storage, times(1)).getPermissions(User.class, USER_ID, Geofence.class, 0);
        verify(actionLogger, times(2)).link(any(), eq(ADMIN_ID), eq(User.class), eq(USER_ID), eq(Geofence.class), anyLong());
        verify(cacheManager, times(2)).invalidatePermission(
                eq(true), eq(User.class), eq(USER_ID), eq(Geofence.class), anyLong(), eq(true));
    }

    @Test
    public void testBulkAddWithEverythingLinkedDoesNothing() throws Exception {
        when(storage.getPermissions(User.class, USER_ID, Geofence.class, 0))
                .thenReturn(List.of(new Permission(User.class, USER_ID, Geofence.class, 10)));

        resource.add(List.of(userGeofence(USER_ID, 10)));

        verify(storage, never()).addPermission(any());
        verify(actionLogger, never()).link(any(), anyLong(), any(), anyLong(), any(), anyLong());
    }

}
