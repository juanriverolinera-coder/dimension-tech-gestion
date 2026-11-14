# ARCA — Facturación electrónica WSFEv1

Estado: arquitectura seleccionada; homologación y validación contable pendientes.

## 1. Servicio y alcance

Para la operación inicial de Dimensión Tech se selecciona **WSFEv1** para comprobantes electrónicos del mercado interno con CAE. La documentación oficial de ARCA identifica WSFEv1 como el servicio para comprobantes A, B, C y M sin detalle de ítems; WSMTXCA se reserva para comprobantes A/B con detalle de artículos.

Documentación oficial:
- https://www.arca.gob.ar/ws/documentacion/ws-factura-electronica.asp
- https://www.arca.gob.ar/ws/documentacion/homologacion-externa.asp
- https://www.arca.gob.ar/ws/documentacion/certificados.asp
- Manual WSFEv1 y versiones vigentes: consultar siempre el micrositio oficial antes de cada release.

La documentación de homologación publicada por ARCA muestra WSFEv1 versión 4.8. El sistema debe implementar los cambios normativos aplicables y no congelarse en manuales antiguos.

## 2. Requisito normativo de receptor

La condición frente al IVA del receptor debe formar parte del snapshot fiscal de cada comprobante. La RG 5616/2024 incorporó adecuaciones al intercambio por web service; la condición de IVA del receptor es obligatoria para las emisiones alcanzadas desde el 1 de septiembre de 2026 según el calendario normativo publicado.

Regla de diseño: el backend debe obtener y validar la condición fiscal del receptor, conservar la fuente y la fecha de consulta, y permitir corrección autorizada. No usar inferencias automáticas por letra de comprobante como dato definitivo. El SDK comunitario incorpora un fallback por clase de comprobante; Dimensión Tech debe enviar el valor explícito y no depender de ese fallback.

Fuente normativa: https://www.argentina.gob.ar/normativa/nacional/norma-407369/texto

## 3. Flujo de emisión

1. La venta/operación comercial se confirma en el sistema.
2. Se genera una solicitud fiscal inmutable con snapshot de emisor, receptor, punto de venta, tipo, fecha, moneda, cotización, importes, impuestos y conceptos.
3. Se valida que el punto de venta y la configuración fiscal estén vigentes.
4. Se consulta el último comprobante autorizado por tipo y punto de venta; la operación local se serializa para evitar dos emisores concurrentes con el mismo número.
5. Se solicita CAE por WSFEv1.
6. Se guarda el request, respuesta saneada, número, CAE, vencimiento, QR/datos de representación y estado.
7. Se genera la representación impresa desde el comprobante autorizado.

Estados internos mínimos: BORRADOR, PENDIENTE, ENVIANDO, AUTORIZADO, RECHAZADO, RESULTADO_DESCONOCIDO, ANULADO_POR_NOTA_CREDITO (solo cuando corresponda al circuito documental; no borrar el original).

**Timeout crítico:** si la conexión se corta durante la autorización, el resultado es desconocido. No reenviar ciegamente la misma solicitud. Consultar el comprobante por tipo, punto de venta y número con la operación de consulta de ARCA; reconciliar primero. La autorización fiscal no se debe tratar como una operación HTTP idempotente propia.

Notas de crédito/débito: emitir como documentos nuevos relacionados con el comprobante original; nunca editar ni borrar el original autorizado.

## 4. Autenticación y certificados

- WSAA para obtener tickets de acceso.
- Certificado digital diferente por ambiente.
- Homologación mediante WSASS.
- Producción mediante certificado de producción y delegación/autorización del servicio correspondiente.
- Certificado, clave privada, contraseña y ticket se guardan fuera del repositorio, cifrados y con permisos mínimos.
- Renovación y caché de tickets coordinadas por CUIT y ambiente.
- No registrar cuerpos SOAP ni credenciales en logs.

Fuente: https://www.arca.gob.ar/ws/documentacion/certificados.asp

## 5. Reutilización de software

### Candidatos reutilizables evaluados

**Candidato recomendado para evaluación:**

Repositorio: https://github.com/fr4ncisx/arca-sdk-java

- SDK Java para WSAA, WSFEv1 y otros servicios.
- Licencia declarada: Apache-2.0.
- Versión documentada: 1.3.1.
- Requiere Java 17+ y Maven 3.9+.
- No está publicado en Maven Central según su README; exige compilar/instalar desde el código fuente.
- El proyecto se identifica como beta-release.
- El changelog 1.3.0 incorpora el tipo explícito de condición IVA del receptor.
- Actualiza Bouncy Castle a 1.86 y documenta controles de seguridad, recuperación ante timeout y pruebas optativas de homologación.
- El propio proyecto aclara que las pruebas reales de homologación pueden quedar sin ejecutar. Un build verde no prueba conectividad real ni autorización de comprobantes.

Fuentes:
- https://github.com/fr4ncisx/arca-sdk-java
- https://github.com/fr4ncisx/arca-sdk-java/blob/main/CHANGELOG.md
- https://github.com/fr4ncisx/arca-sdk-java/blob/main/SECURITY.md
- https://github.com/fr4ncisx/arca-sdk-java/blob/main/LICENSE

**Alternativa secundaria evaluada:**

Repositorio: https://github.com/santiescobares/j-arca

- Implementa WSAA, WSFEv1, consulta de padrón, WSCDC y QR; incluye starter Spring Boot.
- Licencia declarada: Apache-2.0.
- Requiere Java 21+ y Maven 3.9+.
- Distribución documentada mediante JitPack.
- Su POM consultado declara Bouncy Castle 1.78.1; requiere revisión de vulnerabilidades y actualización antes de adoptarlo.
- Tiene pruebas de homologación opcionales, que requieren certificado y CUIT de prueba.

Fuentes:
- https://github.com/santiescobares/j-arca
- https://github.com/santiescobares/j-arca/blob/main/pom.xml
- https://github.com/santiescobares/j-arca/blob/main/LICENSE

**Resultado de comparación:** se prefiere evaluar primero `fr4ncisx/arca-sdk-java` por su línea Java 17, actualización criptográfica más reciente y controles documentados para operaciones con resultado incierto. `j-arca` queda registrado como alternativa de respaldo, no como dependencia aprobada.

### Decisión

No reescribir SOAP, WSAA ni los modelos WSFEv1 desde cero si el SDK recomendado supera la evaluación. Integrarlo detrás de una interfaz propia `ArcaGateway` para que el resto del sistema no dependa del proveedor comunitario. Fijar una versión/commit exactos, revisar dependencias y licencia, ejecutar tests unitarios y de seguridad, y completar homologación antes de habilitar producción.

Si el SDK no supera esa validación, conservar el adaptador y reemplazar solo su implementación por un cliente SOAP basado en WSDL oficial. No importar código de repositorios Odoo/Python a la aplicación Java.

## 6. Modelo de datos requerido

- `configuracion_fiscal`: régimen, CUIT emisor, ambiente, vigencia, moneda y parámetros por fecha.
- `puntos_venta_fiscales`: punto de venta, tipo de emisión, ambiente y vigencia.
- `receptores_fiscales_snapshot`: identidad y condición IVA congeladas por comprobante.
- `comprobantes_fiscales`: tipo, punto de venta, número, fecha, estado, moneda, cotización, subtotal, impuestos, total, CAE y vencimiento.
- `comprobantes_fiscales_detalles`: conceptos y alícuotas cuando corresponda al modelo interno.
- `solicitudes_fiscales`: request/response saneados, servicio, ambiente, intento, resultado, código de error y correlación.
- `comprobantes_relaciones`: relación explícita entre comprobante original y nota de crédito/débito.

El estado fiscal y el estado de cobro son independientes. No marcar como pagada una factura solo porque ARCA devolvió CAE.

## 7. Pendientes de validación

- Confirmar con el contador el régimen, tipos de comprobante, tratamiento de señas/anticipos, notas de crédito y momento fiscal de cada operación.
- Confirmar punto de venta y delegación del servicio ARCA.
- Obtener certificado de homologación y CUIT de prueba.
- Probar catálogo, último número, emisión C, consulta, rechazo, timeout y recuperación sin duplicar comprobantes.
- Revisar el manual oficial vigente y sus cambios normativos antes de pasar a producción.

## 8. Operatoria actual de Dimensión Tech (confirmación del titular, 2026-11-14)

- El titular informa que actualmente factura tanto desde el portal web de ARCA como desde una aplicación de contaduría mediante suscripción.
- Esta confirmación indica que ya existe una operatoria de facturación electrónica, pero **no identifica por sí sola** el punto de venta, el servicio delegado, el proveedor de la aplicación ni el mecanismo técnico utilizado por esa aplicación.
- La integración propia de Dimensión Tech se diseñará de forma independiente de la aplicación contable contratada. No se presupone que dicha aplicación exponga API, exportación automática ni acceso a sus credenciales.
- Durante la transición, el sistema debe permitir registrar una referencia externa del comprobante emitido fuera de Dimensión Tech, incluyendo tipo, punto de venta, número, fecha, importe, CAE y estado de conciliación, evitando volver a emitir la misma operación.
- Debe existir una política configurable para asignar puntos de venta y evitar que dos sistemas emitan concurrentemente con el mismo punto de venta. No habilitar emisión propia hasta verificar la configuración ARCA y acordar con el contador cómo se distribuirá la emisión entre los sistemas.
- No se solicitarán CUIT, claves fiscales, certificados, claves privadas ni tokens por chat. Esos datos se incorporarán únicamente mediante un mecanismo seguro del entorno cuando corresponda.
- El nombre de la aplicación contable y el punto de venta actual pueden relevarse más adelante, cuando sea necesario definir la convivencia y la migración. No bloquean el diseño desacoplado ni las pruebas locales del adaptador.
