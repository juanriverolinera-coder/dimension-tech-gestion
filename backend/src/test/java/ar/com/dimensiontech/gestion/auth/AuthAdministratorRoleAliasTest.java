package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Regression test for administrator aliases used by account administration. */
class AuthAdministratorRoleAliasTest {

    @Test
    void secondaryAdministratorCanCreateEmployeeAccount() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UUID personId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID areaId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID adminUserId = UUID.randomUUID();

        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    return sql.contains("FROM dimension_tech.usuario_roles")
                            && (sql.contains("'ADMIN_SECUNDARIO'") || sql.contains("'ADMINISTRADOR_SECUNDARIO'"))
                            ? 1 : 0;
                });
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    @SuppressWarnings("rawtypes")
                    RowMapper mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    if (sql.contains("SELECT id, estado FROM dimension_tech.usuarios")) return List.of();
                    if (sql.contains("FROM dimension_tech.empleados")) {
                        when(rs.getObject("id", UUID.class)).thenReturn(employeeId);
                    } else if (sql.contains("FROM dimension_tech.sucursales")) {
                        when(rs.getObject("id", UUID.class)).thenReturn(branchId);
                    } else if (sql.contains("FROM dimension_tech.puestos p")) {
                        when(rs.getObject("puesto_id", UUID.class)).thenReturn(positionId);
                        when(rs.getObject("area_id", UUID.class)).thenReturn(areaId);
                        when(rs.getObject("rol_id", UUID.class)).thenReturn(roleId);
                        when(rs.getString("puesto_nombre")).thenReturn("Técnico");
                        when(rs.getString("rol_codigo")).thenReturn("TECNICO");
                        when(rs.getString("rol_nombre")).thenReturn("Técnico");
                    } else if (sql.contains("FROM dimension_tech.asignaciones_laborales al")) {
                        when(rs.getObject("id", UUID.class)).thenReturn(assignmentId);
                        when(rs.getObject("sucursal_id", UUID.class)).thenReturn(branchId);
                        when(rs.getObject("area_id", UUID.class)).thenReturn(areaId);
                        when(rs.getObject("puesto_id", UUID.class)).thenReturn(positionId);
                        when(rs.getString("jornada")).thenReturn("COMPLETA");
                        when(rs.getObject("supervisor_empleado_id", UUID.class)).thenReturn(null);
                        when(rs.getObject("vigente_desde", LocalDate.class)).thenReturn(LocalDate.now());
                    }
                    return List.of(mapper.mapRow(rs, 0));
                });

        AuthService service = new AuthService(
                jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        AuthService.SessionUser secondaryAdmin = new AuthService.SessionUser(
                UUID.randomUUID(), adminUserId, "admin-secundario@example.invalid", false);

        AuthService.CreatedUser created = service.createEmployeeUser(
                secondaryAdmin,
                new AuthService.CreateUserCommand(
                        personId, employeeId, "empleado@example.invalid", positionId, branchId));

        assertNotNull(created);
        assertNotNull(created.userId());
        assertNotNull(created.temporaryCredential());
        assertTrue(created.temporaryCredential().length() >= 16);
        verify(jdbc, times(2)).queryForObject(
                argThat((String sql) -> sql.contains("'ADMIN_SECUNDARIO'")
                        && sql.contains("'ADMINISTRADOR_SECUNDARIO'")),
                eq(Integer.class), any(Object[].class));
    }
}
