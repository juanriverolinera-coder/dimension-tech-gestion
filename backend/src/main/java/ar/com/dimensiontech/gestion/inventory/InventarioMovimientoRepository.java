package ar.com.dimensiontech.gestion.inventory;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface InventarioMovimientoRepository extends Repository<InventarioMovimiento, UUID> {
    List<InventarioMovimiento> findBySucursalIdAndItemIdAndTipoMovimientoIsNotNullOrderByCreadoEnAscIdAsc(
            UUID sucursalId, UUID itemId);
}
