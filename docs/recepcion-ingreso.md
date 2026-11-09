# Proceso de recepción e ingreso de dispositivos

## Objetivo

Registrar de forma ordenada el ingreso de cada dispositivo a Dimensión Tech y dejar constancia del estado físico en el que lo entrega el cliente.

## 1. Recepción del cliente

La persona de recepción escucha el problema informado por el cliente y lo registra con sus propias palabras, sin convertirlo todavía en un diagnóstico técnico.

Ejemplos:
- "Se me apagó".
- "Se me rompió".
- "No anda".
- "No saco buenas fotos".

Este dato se guarda como **problema informado por el cliente**.

## 2. Datos del cliente

- Nombre y apellido.
- Número de teléfono de contacto.

La aplicación debe permitir buscar clientes existentes para evitar duplicados.

## 3. Identificación del dispositivo

- Marca y modelo.
- IMEI, si se puede consultar.
- Otros identificadores que se definan más adelante.

El IMEI es opcional. Si el equipo no enciende o no se puede consultar, se registra como "No disponible" y no se bloquea el ingreso.

## 4. Inspección física

Registrar el estado observable al recibir el equipo:
- Golpes.
- Pantalla o tapa rajada.
- Partes pegadas o reparaciones visibles.
- Partes faltantes.
- Otros daños o marcas relevantes.

La inspección visual no reemplaza el diagnóstico técnico.

## 5. Fotografías

La aplicación permitirá tomar o adjuntar fotos como constancia del estado de ingreso:
- Frente y pantalla.
- Parte trasera y tapa.
- Laterales y bordes.
- Daños o detalles particulares.

## 6. Orden de trabajo y comprobantes

Al confirmar el ingreso, el sistema genera un número único de orden de trabajo, por ejemplo: `DT-2026-00001`.

Se emitirán dos elementos con el mismo número:
- **Ticket para el cliente:** comprobante con los datos básicos del taller, número de orden, fecha, datos del cliente y resumen/identificación del equipo.
- **Etiqueta para el dispositivo:** etiqueta pequeña para pegar al celular, con el número de orden en tamaño legible. No debe incluir datos personales del cliente.

El ticket permite al cliente identificar y reclamar su equipo. La etiqueta permite al taller mantener identificado el dispositivo durante todo el proceso.

## 7. Estados de la orden de trabajo

La orden avanzará por estos estados:

1. **Ingresado:** equipo recibido y registrado.
2. **Contactado:** se tomó contacto con el cliente o se está gestionando el diagnóstico.
3. **Cotizado:** se informó el presupuesto.
4. **Esperando respuesta / aprobación:** el cliente todavía no aceptó ni rechazó el presupuesto.
5. **En reparación:** trabajo autorizado y en curso.
6. **En espera de repuesto:** la reparación está detenida porque falta conseguir o recibir una pieza.
7. **Terminado:** reparación finalizada y equipo listo para retirar.
8. **Entregado:** equipo devuelto al cliente.
9. **Cerrado:** orden administrativamente finalizada.

**Estado excepcional:**
- **Reparación sin solución:** no fue posible resolver la falla. Debe registrarse el resultado y comunicarse al cliente; luego se coordina la devolución y el cierre.

Los estados deben poder cambiarse desde la ficha de la orden y guardar fecha, hora y usuario responsable de cada cambio. "En espera de repuesto" debe permitir registrar qué repuesto falta y, si se conoce, la fecha estimada de llegada.

## Principios del registro

- Diferenciar el relato del cliente del diagnóstico del técnico.
- No exigir IMEI cuando no pueda obtenerse.
- Registrar daños preexistentes y fotografías antes de iniciar cualquier reparación.
- No guardar contraseñas ni códigos de desbloqueo como texto sin definir previamente un procedimiento seguro y consentimiento explícito.
- El ticket y la etiqueta deben compartir el número de orden; la etiqueta no debe exponer datos personales.

## Datos pendientes de definir

- Si se registra DNI u otro dato del cliente.
- Si se registra patrón/PIN y bajo qué procedimiento seguro.
- Si se detallan accesorios recibidos junto con el equipo.
- Si el cliente firma una constancia de recepción.
- Datos definitivos que aparecerán en el ticket y tamaño/formato de la etiqueta.
