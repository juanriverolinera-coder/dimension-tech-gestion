package ar.com.dimensiontech.gestion.rrhh;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface LegajoRepository extends JpaRepository<LegajoLaboral, UUID> {}

interface HistorialLaboralRepository extends JpaRepository<HistorialLaboral, UUID> {
    List<HistorialLaboral> findByEmpleadoIdOrderByFechaEventoDescCreatedAtDescId(UUID empleadoId);
}

interface LicenciaLaboralRepository extends JpaRepository<LicenciaLaboral, UUID> {
    List<LicenciaLaboral> findByEmpleadoIdOrderByFechaInicioDescCreatedAtDescId(UUID empleadoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LicenciaLaboral> findLockedById(UUID id);
}

interface AdjuntoLaboralRepository extends JpaRepository<AdjuntoLaboral, UUID> {
    List<AdjuntoLaboral> findByEmpleadoIdOrderByCreatedAtDescId(UUID empleadoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AdjuntoLaboral> findLockedById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<AdjuntoLaboral> findForDownloadById(UUID id);
}
