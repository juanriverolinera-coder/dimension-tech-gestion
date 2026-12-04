package ar.com.dimensiontech.gestion.interventions;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.quality.QualityService;
import ar.com.dimensiontech.gestion.orders.OrderService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Exercises workshop persistence, branch permissions, work periods and quality using the migrated PostgreSQL schema. */
class WorkshopServiceFullSchemaIntegrationTest {

    @Test
    void interventionLifecycleAndQualityControlPersistWithoutChangingReceptionState() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        DriverManagerDataSource source = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InterventionService interventions = new InterventionService(jdbc, auth);
        QualityService quality = new QualityService(jdbc, auth);
        OrderService orders = new OrderService(jdbc, auth);

        tx.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), f.userId(), "workshop-ci@example.invalid", false);

            assertEquals(1, interventions.ordersForWorkshop(actor, f.branchId()).size());
            var intervention = interventions.create(actor, f.orderId(),
                    new InterventionService.CreateIntervention("REPARACION", "Cambio de módulo",
                            "ALTA", null, null));
            assertEquals("PENDIENTE", intervention.state());

            interventions.assignParticipant(actor, intervention.id(), f.employeeId(), "TECNICO");
            assertEquals(1, interventions.get(actor, intervention.id()).participants().size());
            ResponseStatusException duplicateAssignment = assertThrows(ResponseStatusException.class,
                    () -> interventions.assignParticipant(actor, intervention.id(), f.employeeId(), "TECNICO"));
            assertEquals(org.springframework.http.HttpStatus.CONFLICT, duplicateAssignment.getStatusCode());
            ResponseStatusException pauseBeforeStart = assertThrows(ResponseStatusException.class,
                    () -> interventions.pause(actor, intervention.id(), "No iniciada"));
            assertEquals(org.springframework.http.HttpStatus.CONFLICT, pauseBeforeStart.getStatusCode());
            assertEquals("PENDIENTE", interventions.get(actor, intervention.id()).state());

            assertEquals("EN_CURSO", interventions.start(actor, intervention.id()).state());
            assertEquals("PAUSADA", interventions.pause(actor, intervention.id(), "Esperando repuesto").state());
            assertEquals("EN_CURSO", interventions.start(actor, intervention.id()).state());
            var completed = interventions.complete(actor, intervention.id(), "Trabajo terminado");
            assertEquals("COMPLETADA", completed.state());
            assertEquals(2, completed.workPeriods().size());
            assertTrue(completed.workPeriods().stream().allMatch(p -> p.finishedAt() != null));

            assertThrows(ResponseStatusException.class,
                    () -> interventions.start(actor, intervention.id()));
            assertEquals("COMPLETADA", jdbc.queryForObject(
                    "SELECT estado FROM dimension_tech.orden_intervenciones WHERE id = ?",
                    String.class, intervention.id()));

            var control = quality.create(actor, f.orderId(), intervention.id());
            assertEquals("PENDIENTE", control.result());
            ResponseStatusException pendingQuality = assertThrows(ResponseStatusException.class,
                    () -> quality.finalizeControl(actor, control.id()));
            assertEquals(org.springframework.http.HttpStatus.CONFLICT, pendingQuality.getStatusCode());
            assertEquals("PENDIENTE", quality.get(actor, control.id()).result());
            ResponseStatusException qualityGate = assertThrows(ResponseStatusException.class,
                    () -> orders.changeStatus(actor, f.orderId(), "ENTREGADA", "Prueba de bloqueo por calidad"));
            assertTrue(qualityGate.getReason().contains("control de calidad"));
            assertEquals("CI-RECIBIDA-" + f.tag(), jdbc.queryForObject("""
                    SELECT eo.codigo FROM dimension_tech.ordenes o
                    JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                    WHERE o.id = ?
                    """, String.class, f.orderId()));
            assertEquals(1, control.results().size());
            assertThrows(ResponseStatusException.class,
                    () -> quality.create(actor, f.orderId(), intervention.id()));
            var result = control.results().get(0);
            ResponseStatusException invalidResult = assertThrows(ResponseStatusException.class,
                    () -> quality.recordResult(actor, control.id(), result.id(),
                            new QualityService.RecordResult("INVALIDO", "No debe persistirse")));
            assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, invalidResult.getStatusCode());
            assertEquals("PENDIENTE", quality.get(actor, control.id()).results().get(0).result());
            quality.recordResult(actor, control.id(), result.id(),
                    new QualityService.RecordResult("APROBADO", "Prueba funcional correcta"));
            var finalized = quality.finalizeControl(actor, control.id());
            assertEquals("APROBADO", finalized.result());
            assertNotNull(finalized.finishedAt());
            ResponseStatusException lateResult = assertThrows(ResponseStatusException.class,
                    () -> quality.recordResult(actor, control.id(), result.id(),
                            new QualityService.RecordResult("FALLIDO", "No debe modificarse un control cerrado")));
            assertEquals(org.springframework.http.HttpStatus.CONFLICT, lateResult.getStatusCode());
            assertEquals("APROBADO", quality.get(actor, control.id()).results().get(0).result());
            ResponseStatusException budgetGate = assertThrows(ResponseStatusException.class,
                    () -> orders.changeStatus(actor, f.orderId(), "ENTREGADA", "Prueba de bloqueo por presupuesto"));
            assertTrue(budgetGate.getReason().contains("presupuesto"));
            assertEquals("CI-RECIBIDA-" + f.tag(), jdbc.queryForObject("""
                    SELECT eo.codigo FROM dimension_tech.ordenes o
                    JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                    WHERE o.id = ?
                    """, String.class, f.orderId()));
            assertEquals(9, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.auditoria_eventos
                    WHERE entidad_id IN (?, ?, ?)
                    """, Integer.class, intervention.id(), control.id(), result.id()));

            status.setRollbackOnly();
        });
    }

    @Test
    void workshopPermissionIsRequiredBeforeQueueDataCanBeRead() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        DriverManagerDataSource source = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InterventionService interventions = new InterventionService(jdbc, auth);
        QualityService quality = new QualityService(jdbc, auth);
        OrderService orders = new OrderService(jdbc, auth);

        tx.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            UUID roleWithoutWorkshop = UUID.randomUUID();
            UUID user = UUID.randomUUID();
            UUID person = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Usuario', 'Sin taller', 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, person, "NO-WORKSHOP-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'HASH-SINTETICO', 'activo', false, now(), now())
                    """, user, person, "no-workshop-" + f.tag() + "@example.invalid");
            jdbc.update("INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo) VALUES (?, ?, 'Sin permisos de taller', 1, true)",
                    roleWithoutWorkshop, "CI_NO_WORKSHOP_" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, ?, ?, now())
                    """, UUID.randomUUID(), user, roleWithoutWorkshop, f.branchId(), f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                    VALUES (?, 'clientes.ver', 'CLIENTES', 'VER', 'CLIENTES')
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID());
            UUID permission = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.permisos WHERE codigo = 'clientes.ver'
                    """, UUID.class);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos
                        (id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'SUCURSAL', now())
                    """, UUID.randomUUID(), roleWithoutWorkshop, permission);

            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), user, "no-workshop@example.invalid", false);
            assertThrows(ResponseStatusException.class,
                    () -> interventions.ordersForWorkshop(actor, f.branchId()));
            assertThrows(ResponseStatusException.class,
                    () -> interventions.create(actor, f.orderId(),
                            new InterventionService.CreateIntervention("REPARACION", "No autorizado", "NORMAL", null, null)));
            assertThrows(ResponseStatusException.class,
                    () -> quality.create(actor, f.orderId(), null));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.orden_intervenciones WHERE orden_id = ?
                    """, Integer.class, f.orderId()));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.controles_calidad WHERE orden_id = ?
                    """, Integer.class, f.orderId()));
            // A role scoped to one branch must not expose workshop data or delivery actions in another.
            UUID scopedPerson = UUID.randomUUID(), scopedUser = UUID.randomUUID(), scopedRole = UUID.randomUUID();
            UUID scopedEmployee = UUID.randomUUID(), scopedArea = UUID.randomUUID(), scopedPosition = UUID.randomUUID();
            UUID otherBranch = UUID.randomUUID(), otherOrder = UUID.randomUUID();
            UUID organizationId = jdbc.queryForObject(
                    "SELECT organizacion_id FROM dimension_tech.sucursales WHERE id = ?",
                    UUID.class, f.branchId());
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                         estado, creada_en, actualizada_en)
                    VALUES (?, ?, ?, 'Sucursal secundaria CI', 'sucursal', 'AR',
                            'America/Argentina/Buenos_Aires', 'activa', now(), now())
                    """, otherBranch, organizationId, "WCO-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Usuario', 'Sucursal única', 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, scopedPerson, "SCOPED-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.empleados
                        (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
                    VALUES (?, ?, ?, current_date, 'ACTIVO', now())
                    """, scopedEmployee, scopedPerson, "SC-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.areas (id, nombre, activa)
                    VALUES (?, 'Área de sucursal única', true)
                    """, scopedArea);
            jdbc.update("""
                    INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
                    VALUES (?, ?, 'Técnico sucursal única', 'Puesto de prueba', true)
                    """, scopedPosition, scopedArea);
            jdbc.update("""
                    INSERT INTO dimension_tech.asignaciones_laborales
                        (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
                         vigente_desde, vigente_hasta, motivo_cambio)
                    VALUES (?, ?, ?, ?, ?, 'COMPLETA', current_date - 1, NULL, 'Alta de prueba')
                    """, UUID.randomUUID(), scopedEmployee, f.branchId(), scopedArea, scopedPosition);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, ?, 'HASH-SINTETICO', 'activo', false, now(), now())
                    """, scopedUser, scopedPerson, scopedEmployee, "scoped-" + f.tag() + "@example.invalid");
            jdbc.update("""
                    INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                    VALUES (?, ?, 'Taller de una sucursal', 1, true)
                    """, scopedRole, "CI_SCOPED_WORKSHOP_" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.puesto_roles
                        (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                    VALUES (?, ?, ?, true, ?, now())
                    """, UUID.randomUUID(), scopedPosition, scopedRole, f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                    VALUES (?, ?, ?, ?, ?, now(), true, ?)
                    """, UUID.randomUUID(), scopedUser, scopedRole, f.branchId(), f.userId(), scopedPosition);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                        (id, usuario_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, ?, now())
                    """, UUID.randomUUID(), scopedUser, f.branchId(), f.userId());
            for (String code : new String[] {"intervenciones.ver", "ordenes.cambiar_estado"}) {
                UUID permissionId = jdbc.queryForObject(
                        "SELECT id FROM dimension_tech.permisos WHERE codigo = ?",
                        UUID.class, code);
                jdbc.update("""
                        INSERT INTO dimension_tech.rol_permisos
                            (id, rol_id, permiso_id, alcance, creado_en)
                        VALUES (?, ?, ?, 'SUCURSAL', now())
                        """, UUID.randomUUID(), scopedRole, permissionId);
            }
            jdbc.update("""
                    INSERT INTO dimension_tech.ordenes
                        (id, numero_orden, secuencia_anual, anio, sucursal_id,
                         cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
                         fecha_recepcion, creado_por, creado_en, actualizado_en)
                    SELECT ?, ?, 2, 2099, ?, cliente_id, equipo_id, estado_orden_id,
                           'normal', 'mostrador', now(), creado_por, now(), now()
                      FROM dimension_tech.ordenes WHERE id = ?
                    """, otherOrder, "OT-" + f.tag(), otherBranch, f.orderId());

            AuthService.SessionUser scopedActor = new AuthService.SessionUser(
                    UUID.randomUUID(), scopedUser, "scoped@example.invalid", false);
            assertTrue(auth.effectivePermissions(scopedActor, f.branchId()).contains("intervenciones.ver"));
            ResponseStatusException crossBranchPermissions = assertThrows(ResponseStatusException.class,
                    () -> auth.effectivePermissions(scopedActor, otherBranch));
            assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, crossBranchPermissions.getStatusCode());
            assertEquals(1, interventions.ordersForWorkshop(scopedActor, f.branchId()).size());
            ResponseStatusException crossBranchQueue = assertThrows(ResponseStatusException.class,
                    () -> interventions.ordersForWorkshop(scopedActor, otherBranch));
            assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, crossBranchQueue.getStatusCode());
            ResponseStatusException crossBranchDelivery = assertThrows(ResponseStatusException.class,
                    () -> orders.changeStatus(scopedActor, otherOrder, "ENTREGADA", "Intento fuera de sucursal"));
            assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, crossBranchDelivery.getStatusCode());
            assertEquals("CI-RECIBIDA-" + f.tag(), jdbc.queryForObject("""
                    SELECT eo.codigo FROM dimension_tech.ordenes o
                    JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                    WHERE o.id = ?
                    """, String.class, otherOrder));
            status.setRollbackOnly();
        });
    }

    private Fixture seed(JdbcTemplate jdbc) {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organization = UUID.randomUUID(), branch = UUID.randomUUID();
        UUID person = UUID.randomUUID(), user = UUID.randomUUID(), employee = UUID.randomUUID();
        UUID role = UUID.randomUUID(), area = UUID.randomUUID(), position = UUID.randomUUID();
        UUID customerPerson = UUID.randomUUID(), customer = UUID.randomUUID();
        UUID deviceType = UUID.randomUUID(), brand = UUID.randomUUID(), model = UUID.randomUUID();
        UUID equipment = UUID.randomUUID(), orderState = UUID.randomUUID(), order = UUID.randomUUID();
        UUID test = UUID.randomUUID(), deliveredState = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, organization, "Organización taller " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                     estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                        'activa', now(), now())
                """, branch, organization, "WCI-" + tag, "Taller CI " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Técnico', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, person, tag, "TECH-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.empleados
                    (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
                VALUES (?, ?, ?, current_date, 'ACTIVO', now())
                """, employee, person, "W-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.areas (id, nombre, activa)
                VALUES (?, 'Área técnica CI', true)
                """, area);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
                VALUES (?, ?, 'Técnico CI', 'Puesto de prueba', true)
                """, position, area);
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
                     vigente_desde, vigente_hasta, motivo_cambio)
                VALUES (?, ?, ?, ?, ?, 'COMPLETA', current_date - 1, NULL, 'Alta de prueba')
                """, UUID.randomUUID(), employee, branch, area, position);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, ?, 'HASH-SINTETICO', 'ACTIVO', false, now(), now())
                """, user, person, employee, "workshop-" + tag + "@example.invalid");
        jdbc.update("""
                INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                VALUES (?, ?, 'Rol integral taller CI', 1, true)
                """, role, "CI_WORKSHOP_" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles
                    (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), position, role, user);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                VALUES (?, ?, ?, ?, ?, now(), true, ?)
                """, UUID.randomUUID(), user, role, branch, user, position);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                    (id, usuario_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), user, branch, user);
        for (String code : new String[] {"intervenciones.ver", "intervenciones.crear",
                "intervenciones.asignar", "intervenciones.trabajar", "calidad.ver", "ordenes.cambiar_estado",
                "calidad.crear", "calidad.registrar", "calidad.finalizar"}) {
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'TALLER', 'GESTIONAR', 'ORDEN')
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID(), code);
            UUID permission = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.permisos WHERE codigo = ?
                    """, UUID.class, code);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos
                        (id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'GLOBAL', now())
                    """, UUID.randomUUID(), role, permission);
        }

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Cliente', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, customerPerson, tag, "C-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria,
                     limite_credito, moneda_credito, plazo_credito_dias,
                     requiere_aprobacion_credito, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, 'manual', 'particular', 0, 'ARS', 0, false,
                        'activo', now(), now())
                """, customer, customerPerson, "CLI-W-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
                VALUES (?, ?, 'Teléfono CI', false, 'activo')
                """, deviceType, "W-CEL-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
                VALUES (?, ?, 'activa', now())
                """, brand, "Marca taller " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
                VALUES (?, ?, ?, 'activo', now())
                """, model, brand, "Modelo taller " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.equipos
                    (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, now(), now())
                """, equipment, deviceType, brand, model);
        jdbc.update("""
                INSERT INTO dimension_tech.estados_orden
                    (id, codigo, nombre, orden_visual, es_final, activo)
                VALUES (?, ?, 'Recibida CI', 1, false, true)
                """, orderState, "CI-RECIBIDA-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id,
                     cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
                     fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, ?, 1, 2099, ?, ?, ?, ?, 'normal', 'mostrador',
                        now(), ?, now(), now())
                """, order, "CI-OT-" + tag, branch, customer, equipment, orderState, user);
        jdbc.update("""
                INSERT INTO dimension_tech.estados_orden
                    (id, codigo, nombre, orden_visual, es_final, activo)
                VALUES (?, 'ENTREGADA', 'Entregada CI', 99, true, true)
                """, deliveredState);
        jdbc.update("""
                INSERT INTO dimension_tech.catalogo_pruebas
                    (id, codigo, nombre, categoria, obligatoria_por_defecto, activa)
                VALUES (?, ?, 'Prueba de encendido', 'FUNCIONAL', true, true)
                """, test, "W-POWER-" + tag);

        return new Fixture(tag, branch, user, employee, order);
    }

    private record Fixture(String tag, UUID branchId, UUID userId, UUID employeeId, UUID orderId) {}
}
