-- Integridad de referencias tipadas en alertas, notificaciones y cola offline.
-- Las alertas/notificaciones admiten cero o una entidad; outbox exige exactamente una.
-- No se agregan reglas comerciales ni datos reales.
BEGIN;

ALTER TABLE dimension_tech."alertas"
  ADD CONSTRAINT "ck_alertas_referencia_tipada_max_una"
  CHECK (
    num_nonnulls(
      "orden_id",
      "venta_id",
      "tarea_id",
      "agenda_evento_id",
      "cliente_id",
      "producto_id",
      "comprobante_fiscal_id",
      "empleado_id"
    ) <= 1
  );

ALTER TABLE dimension_tech."notificaciones"
  ADD CONSTRAINT "ck_notificaciones_referencia_tipada_max_una"
  CHECK (
    num_nonnulls(
      "orden_id",
      "venta_id",
      "tarea_id",
      "agenda_evento_id",
      "cliente_id",
      "producto_id",
      "comprobante_fiscal_id",
      "empleado_id"
    ) <= 1
  );

ALTER TABLE dimension_tech."outbox_eventos"
  ADD CONSTRAINT "ck_outbox_eventos_referencia_tipada_exactamente_una"
  CHECK (
    num_nonnulls("orden_id", "tarea_id", "agenda_evento_id") = 1
  );

COMMIT;
