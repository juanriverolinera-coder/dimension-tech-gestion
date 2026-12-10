package ar.com.dimensiontech.gestion.inventory;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface InventarioExistenciaRepository extends Repository<InventarioExistencia, UUID> {
    @Query(value = """
            SELECT e.* FROM dimension_tech.inventario_existencias e
              JOIN dimension_tech.depositos d ON d.id = e.deposito_id
             WHERE d.sucursal_id = :sucursalId AND e.stock_cuarentena > 0
             ORDER BY e.producto_id, e.deposito_id
            """, nativeQuery = true)
    List<InventarioExistencia> findConStockCuarentena(@Param("sucursalId") UUID sucursalId);
}
