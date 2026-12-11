package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "rrhh_adjuntos")
class AdjuntoLaboral {
    @Id
    UUID id;
    @Column(name = "empleado_id")
    UUID empleadoId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_documento")
    TipoDocumento tipoDocumento;
    @Column(name = "nombre_archivo")
    String nombreArchivo;
    @Column(name = "content_type")
    String contentType;
    @Column(name = "tamano_bytes")
    long tamanoBytes;
    String observacion;
    @Column(name = "subido_por")
    UUID subidoPor;
    @Column(name = "created_at")
    Instant createdAt;
    @Column(name = "storage_key")
    String storageKey;
    String sha256;

    @Enumerated(EnumType.STRING)
    Carpeta carpeta;
    @Column(name = "clase_documental")
    String claseDocumental;
    @Column(name = "fecha_documento")
    LocalDate fechaDocumento;

    protected AdjuntoLaboral() {}

    Adjunto datos() {
        return new Adjunto(id, empleadoId, tipoDocumento, nombreArchivo, contentType, tamanoBytes,
                observacion, subidoPor, createdAt, carpeta, claseDocumental, fechaDocumento);
    }
}
