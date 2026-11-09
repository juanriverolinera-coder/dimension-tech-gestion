# Proceso de recepción e ingreso de dispositivos

## Objetivo

Registrar de forma ordenada el ingreso de cada dispositivo a Dimensión Tech y dejar constancia del estado físico en el que lo entrega el cliente.

## 1. Recepción del cliente

La persona de recepción escucha el problema informado por el cliente y lo registra con sus propias palabras, sin convertirlo todavía en un diagnóstico técnico.

Ejemplos de problemas informados:
- "Se me apagó".
- "Se me rompió".
- "No anda".
- "No saco buenas fotos".

Este dato se guarda como **falla o problema informado por el cliente**.

## 2. Datos del cliente

La aplicación debe permitir registrar:
- Nombre y apellido.
- Número de teléfono de contacto.

El sistema deberá permitir localizar clientes existentes para evitar duplicados y asociar el nuevo ingreso a su ficha.

## 3. Identificación del dispositivo

Registrar, cuando se pueda obtener:
- Marca.
- Modelo.
- IMEI (si el equipo permite consultarlo).
- Otros identificadores o datos del equipo que se definan más adelante.

El IMEI debe ser opcional en recepción: si el equipo no enciende o no se puede consultar, se registra como "No disponible" y no se bloquea el ingreso.

## 4. Inspección física de recepción

Antes de guardar el equipo, la persona de recepción realiza una revisión visual y registra el estado observable. Como mínimo, contemplar:
- Golpes.
- Pantalla o tapa rajada.
- Partes pegadas o reparaciones visibles.
- Partes faltantes.
- Otros daños o marcas relevantes.

La inspección describe el estado exterior; no reemplaza el diagnóstico técnico.

## 5. Registro fotográfico

La aplicación debe permitir tomar o adjuntar fotografías del equipo al momento de recibirlo. Las imágenes sirven como constancia del estado de ingreso.

Se recomienda fotografiar:
- Frente y pantalla.
- Parte trasera y tapa.
- Laterales y bordes.
- Daños, faltantes o detalles particulares.

## 6. Confirmación del ingreso

Con los datos del cliente, el problema informado, la identificación disponible del dispositivo, la inspección física y las fotografías, se registra el ingreso y se genera una orden de trabajo con un número único.

## Datos pendientes de definir

- Si se registra también el DNI u otro dato del cliente.
- Si se registra el patrón/PIN de desbloqueo y bajo qué procedimiento seguro.
- Si se incluyen accesorios entregados junto con el equipo (funda, cargador, SIM, memoria, bandeja, etc.).
- Si el cliente firma una constancia de recepción.
- Qué estados tendrá la orden desde el ingreso hasta la entrega.

## Principios del registro

- Diferenciar siempre el relato del cliente del diagnóstico del técnico.
- No exigir IMEI cuando no pueda obtenerse.
- Registrar daños preexistentes y fotografías antes de iniciar cualquier reparación.
- No guardar contraseñas ni códigos de desbloqueo como texto sin definir previamente un procedimiento seguro y consentimiento explícito.
