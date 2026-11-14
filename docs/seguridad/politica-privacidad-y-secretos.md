# Política de privacidad, datos de instalación y secretos

Estado: obligatoria para desarrollo, distribución, instalación, pruebas y operación.

## 1. Regla principal

El repositorio debe ser genérico y reutilizable. No debe contener información real de la empresa que instale el sistema, sus titulares, empleados, clientes, proveedores, equipos, cuentas o servicios externos. El código fuente compartido no puede revelar quién opera una instalación ni permitir acceder a sus sistemas.

La aplicación se distribuye sin identidad comercial ni datos de instalación precargados. El nombre comercial, datos fiscales y demás información del titular se completan durante el asistente de instalación/configuración inicial. Los valores de ejemplo deben ser inequívocamente ficticios.

## 2. Datos que nunca deben quedar en el repositorio

- Identidad: razón social, nombre comercial real, CUIT/DNI, domicilio, teléfonos, correos y nombres de titulares, empleados, clientes o proveedores.
- Fiscal: régimen concreto del titular, punto de venta, certificados, claves privadas, credenciales fiscales, tickets WSAA, CAE reales, comprobantes o snapshots reales.
- Bancario/financiero: bancos, sucursales, números/CBU/CVU/alias, titulares, saldos, extractos, movimientos, cuentas virtuales o datos de conciliación reales.
- Pagos y marketplaces: cuentas, usuarios, IDs de vendedor, tokens, secretos de webhook, terminales, tiendas, sucursales, cajas, órdenes, pagos, URLs privadas o identificadores de Mercado Pago, Mercado Libre u otros proveedores.
- Dispositivos e infraestructura: modelos/seriales/IMEI, identificadores de terminal, IDs de instalación, direcciones IP privadas, dominios privados, hostnames, datos de red e identificadores de hardware del negocio.
- Operación: tarifas internas reales, listas de precios no públicas, inventario, costos, proveedores, órdenes de trabajo, ventas, reparaciones, adjuntos, exportaciones y respaldos.

No incluir capturas de paneles, logs, volcados de bases de datos, archivos de configuración reales ni ejemplos copiados de producción.

## 3. Configuración durante la instalación

El asistente inicial debe permitir cargar los datos de la empresa y la instalación, con campos inicialmente vacíos. No debe exigirlos para iniciar una instalación de prueba o una configuración incompleta.

La configuración se separa por ambiente (desarrollo, prueba/homologación y producción) y por integración. Los datos identificatorios y parámetros operativos se guardan en la configuración privada de esa instalación, con cifrado en reposo y acceso restringido. Los secretos se almacenan en un gestor de secretos o almacén seguro equivalente; no se guardan como texto plano en la base de datos ni se devuelven por API después de ingresarlos.

Los módulos de ARCA, Mercado Pago, Mercado Libre, bancos y otros proveedores deben iniciar DESACTIVADOS y SIN VINCULAR. Se habilitan individualmente solo cuando el administrador los configure. La aplicación no debe conectarse a cuentas reales ni enviar datos si no existe configuración completa y activación explícita.

## 4. Secretos y credenciales

- Nunca guardar contraseñas, tokens, API keys, certificados, claves privadas, cookies, códigos de recuperación o secretos webhook en Git, código, frontend, issues, PR, documentación, pruebas, logs o artefactos CI.
- No pedir ni recibir secretos por conversaciones, formularios de soporte o tickets.
- Usar variables de entorno/secret manager del entorno para secretos de ejecución; los archivos .env locales deben estar excluidos de Git.
- Los ejemplos usan valores vacíos o marcadores como REEMPLAZAR_LOCALMENTE_NO_USAR. Nunca usar credenciales aparentemente reales.
- Aplicar mínimo privilegio, rotación, revocación y separación de credenciales por ambiente.
- No exponer secretos en errores, trazas, métricas, reportes, exportaciones ni endpoints de diagnóstico.
- La interfaz muestra solo estado de configuración (configurado/no configurado), nunca el valor secreto.

## 5. Datos ficticios y pruebas

- Fixtures, seeds, capturas y pruebas usan datos inventados, no derivados de personas ni negocios reales.
- Identidades de ejemplo usan dominios reservados como example.com, identificadores sintéticos no válidos para producción y números claramente ficticios.
- No copiar catálogos, inventarios, tarifas, clientes, proveedores ni datos de equipos reales.
- Las pruebas de integraciones usan sandbox/homologación y recursos de prueba. No llaman producción ni generan pagos, facturas, órdenes o transferencias reales.
- Los datos sintéticos llevan marcas DEMO, TEST o EJEMPLO para impedir confundirlos con registros reales.

## 6. Privacidad en la aplicación y operación

- Minimizar la recolección: pedir solo los datos necesarios para la función habilitada.
- Controlar acceso por rol y sucursal en el servidor; registrar auditoría sin incluir secretos ni datos personales innecesarios.
- Enmascarar identificadores y datos personales en logs y pantallas de soporte.
- No enviar datos a analítica, telemetría, publicidad o servicios externos por defecto. Cualquier envío requiere finalidad, configuración explícita y aviso al administrador.
- Los respaldos y exportaciones se cifran, tienen permisos mínimos y política de retención; no se incorporan al repositorio.
- Las herramientas de diagnóstico generan paquetes saneados y excluyen configuración sensible, adjuntos y datos personales por defecto.
- El soporte utiliza ejemplos sintéticos o exportaciones previamente anonimizadas.

## 7. Integraciones

Cada adaptador externo debe ser independiente de los datos de la instalación. El código implementa contratos y validaciones genéricas; CUIT, punto de venta, cuenta vendedora, terminal, tienda, sucursal, IDs externos y credenciales se ingresan en el asistente de configuración segura.

La integración ARCA no tendrá CUIT, régimen, punto de venta, certificado ni datos de titular precargados. Mercado Pago/Mercado Libre no tendrán cuenta, vendedor, terminal, tienda, sucursal, caja, token ni identificador real precargado. Los bancos no tendrán cuentas ni movimientos reales de ejemplo.

## 8. Controles antes de cada commit y release

- Revisar cambios y archivos nuevos buscando secretos, identificadores, nombres, dominios, cuentas y datos reales.
- Ejecutar secret scanning y análisis de dependencias; corregir hallazgos antes de publicar.
- Verificar que .env, certificados, claves, respaldos, exportaciones, archivos de IDE y datos locales estén ignorados por Git.
- Revisar fixtures, logs de CI, capturas, documentación y ejemplos.
- Si se detecta un secreto publicado, revocarlo/rotarlo inmediatamente; borrarlo del último commit no basta porque puede permanecer en el historial. Evaluar limpieza del historial y notificar al responsable.
- Mantener un inventario de datos y una revisión de privacidad para nuevas integraciones.

## 9. Criterio de aceptación

Una copia limpia del repositorio debe poder instalarse sin conocer la identidad del negocio original y sin acceso a ninguna cuenta externa. Toda identidad, dato operativo y credencial se agrega únicamente después de instalar, por un administrador autorizado y mediante configuración protegida.