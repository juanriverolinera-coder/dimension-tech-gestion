# Proceso de recepción e ingreso de dispositivos

## Objetivo

Registrar de forma ordenada el ingreso de cada dispositivo a la empresa y dejar constancia del estado físico en el que lo entrega el cliente.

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

## Ficha de taller y comprobante

- El chequeo funcional y los importes iniciales se registran al emitir la orden. La seña declarada en la ficha informa el saldo estimado y no genera un movimiento de caja.
- El patrón o PIN es opcional y requiere autorización expresa del cliente. El backend guarda el dato en el almacén cifrado de la instalación y conserva en PostgreSQL una referencia. Solo se puede mostrar con permisos de lectura y alta de órdenes para la sucursal y mientras la orden esté abierta. La consulta queda auditada.
- El comprobante en A4 o ticket de 80 mm incluye los daños en seis vistas, el chequeo, los importes y la firma. Recepción puede incluir el patrón de forma explícita al imprimir la copia del cliente. El PIN o contraseña solo se muestra en pantalla. La etiqueta del equipo continúa identificándose con el número de orden.
- En móvil, la acción de cámara solicita la cámara trasera. El selector de archivos permite adjuntar varias imágenes JPEG, PNG o WebP.

## Datos pendientes de definir

- Si se registra DNI u otro dato del cliente.
- Si se detallan accesorios recibidos junto con el equipo.
- Si el cliente firma una constancia de recepción.
- Datos definitivos que aparecerán en el ticket y tamaño/formato de la etiqueta.


## 8. Comunicación con el cliente por WhatsApp Business

Se prevé integrar WhatsApp Business con el sistema para centralizar las comunicaciones de cada orden de trabajo.

### Flujo propuesto para presupuestos

1. El técnico registra el diagnóstico, la reparación recomendada y los repuestos necesarios.
2. El sistema calcula o presenta el costo de los repuestos y el presupuesto de reparación.
3. La persona responsable de recepción revisa y autoriza el envío del presupuesto.
4. El sistema envía al cliente un mensaje de WhatsApp con el número de orden, identificación del equipo, diagnóstico resumido, reparación propuesta e importe.
5. El cliente puede aceptar o rechazar el presupuesto mediante una respuesta o una opción de confirmación.
6. La respuesta recibida se asocia a la orden correspondiente y el sistema actualiza su estado:
   - Si acepta: registrar la autorización y pasar a **En reparación**, siempre que estén dadas las condiciones para comenzar.
   - Si rechaza: registrar el rechazo y dejar la orden pendiente de definir la devolución/cierre.
   - Si pide aclaraciones o no responde: mantener **Esperando respuesta / aprobación** y permitir seguimiento.
7. Guardar fecha y hora del mensaje, respuesta recibida y resultado de la actualización.

### Integración y controles

- La integración automática se realizará mediante la API oficial de WhatsApp Business y un mecanismo de recepción de mensajes (webhook), sujeto a la configuración y aprobación de Meta.
- Cada conversación deberá vincularse con el número de teléfono del cliente y el número de orden. Si hay más de una orden abierta o la respuesta es ambigua, no se cambiará ningún estado automáticamente: se enviará a revisión de recepción.
- El sistema no debe interpretar un mensaje ambiguo como autorización de reparación.
- La recepcionista podrá revisar y corregir manualmente el estado cuando sea necesario, dejando registro de quién realizó el cambio.
- Si WhatsApp no está disponible, debe existir una alternativa para registrar manualmente la comunicación y la decisión del cliente.
- Antes de enviar mensajes, se deberán respetar los requisitos de consentimiento, plantillas y ventanas de conversación aplicables a WhatsApp Business Platform.

**Alcance confirmado por el usuario:** desea que las respuestas de WhatsApp se reciban en el sistema y que la orden se actualice automáticamente cuando la respuesta sea clara y pueda asociarse sin dudas a una orden.


## 9. Diagnóstico técnico y preparación del presupuesto

El diagnóstico debe realizarse antes de preparar o enviar cualquier presupuesto.

1. La orden queda disponible para el técnico asignado.
2. El técnico revisa el dispositivo y realiza las pruebas necesarias.
3. Registra el **diagnóstico técnico**, diferenciándolo del problema que informó el cliente al ingresar el equipo.
4. Indica si encontró la falla mencionada por el cliente, si no pudo reproducirla o si detectó otras fallas adicionales.
5. Detalla cada reparación recomendada y los repuestos necesarios. Para cada repuesto se registran, cuando corresponda, descripción, cantidad, costo para el taller y precio considerado en el presupuesto.
6. Registra mano de obra y cualquier otro concepto que corresponda.
7. Con esa información prepara el presupuesto. La recepción lo revisa y lo comunica al cliente por WhatsApp.
8. La reparación **no comienza hasta que el cliente autorice el presupuesto**. La autorización debe quedar registrada en la orden.

La ficha debe conservar por separado:
- Problema informado por el cliente.
- Resultado de la revisión y diagnóstico del técnico.
- Fallas adicionales detectadas.
- Reparaciones propuestas y repuestos.
- Presupuesto enviado y versión vigente.
- Decisión del cliente y fecha/hora de autorización o rechazo.

## 10. Avisos visibles cuando el cliente responde por WhatsApp

Cuando el cliente autorice el presupuesto por WhatsApp, el sistema debe avisar de forma visible al personal para que la autorización no pase inadvertida aunque nadie esté mirando esa conversación o la orden en ese momento.

El aviso debe:
- Aparecer como notificación destacada en el panel principal y en la sección de notificaciones.
- Mostrar un texto claro, por ejemplo: **“Cliente autorizó la reparación – Orden DT-2026-00001”**.
- Identificar al cliente y el equipo, y permitir abrir directamente la orden.
- Marcar la orden con una señal visual de **Autorización recibida**.
- Permanecer como pendiente/no leída hasta que alguien responsable la abra o la marque como atendida.
- Registrar fecha y hora de recepción, y quién atendió la notificación.
- Si hay un técnico asignado, avisarle también que puede comenzar el trabajo, siempre que no falten repuestos u otras condiciones.

Si el cliente rechaza el presupuesto, pide aclaraciones o envía una respuesta ambigua, el sistema debe generar el aviso correspondiente para recepción y aplicar las reglas de actualización de estado ya definidas. Una respuesta ambigua nunca debe habilitar el inicio de la reparación.


## 11. Pantalla principal del panel de gestión

La pantalla principal debe priorizar el trabajo operativo del taller. Al ingresar, el usuario verá primero la **lista de órdenes listas para reparar**, es decir, órdenes cuyo presupuesto fue autorizado y que tienen disponibles los repuestos y las condiciones necesarias para comenzar.

### Orden de prioridad de la pantalla

1. **Avisos importantes pendientes:** autorizaciones recibidas por WhatsApp, respuestas que requieren revisión y alertas relevantes.
2. **Órdenes listas para reparar:** presupuestos autorizados y repuestos disponibles. Deben destacarse para que el técnico pueda comenzar.
3. **Órdenes en reparación:** trabajos que ya están en curso.
4. **Órdenes bloqueadas o en espera:** por ejemplo, esperando repuesto, autorización o información del cliente.
5. **Órdenes terminadas pendientes de entrega:** equipos listos para retirar.

### Datos visibles en la lista principal

- Número de orden.
- Fecha de ingreso y antigüedad de la orden.
- Cliente.
- Marca y modelo del equipo.
- Trabajo o falla principal.
- Estado actual.
- Técnico asignado.
- Autorización del cliente.
- Disponibilidad de repuestos.
- Acción para abrir la ficha de la orden.

La lista debe permitir buscar y filtrar por número de orden, cliente, equipo, estado y técnico. También debe poder ordenarse por antigüedad y prioridad.

Una orden no debe aparecer como **lista para reparar** si el cliente no autorizó el presupuesto o si falta un repuesto necesario. En esos casos debe mostrarse en su sección de espera con el motivo claramente indicado.


## 12. Roles y visibilidad de las órdenes

El acceso a las órdenes depende del rol de cada usuario:

### Técnico
- Ve las órdenes de trabajo que tiene asignadas.
- Puede abrir la ficha de esas órdenes y cargar el diagnóstico, las fallas detectadas, los repuestos, el presupuesto técnico y el avance de la reparación.
- Recibe avisos relacionados con sus órdenes asignadas, especialmente cuando el cliente autoriza y el trabajo puede comenzar.
- No puede consultar las órdenes asignadas a otros técnicos ni acceder a la vista global del taller.

### Administrador
- Puede consultar todas las órdenes del taller, sin importar qué técnico tenga asignado cada trabajo.
- Puede ver el estado general, reasignar órdenes y supervisar el trabajo.
- Puede acceder a los avisos y al historial de todas las órdenes.

La asignación de una orden y cada cambio de responsable deben quedar registrados con fecha, hora y usuario. Los permisos deben aplicarse también a las búsquedas, filtros, notificaciones y accesos directos: un técnico no debe poder abrir una orden ajena pegando su enlace o número.

La definición de permisos para recepción y otros perfiles se completará al diseñar los usuarios del sistema.


### Recepción
- Puede crear y actualizar la ficha de clientes y registrar el ingreso de dispositivos.
- Puede consultar las órdenes necesarias para la atención al cliente y, en particular, debe tener una vista clara de las órdenes **terminadas y pendientes de entrega**.
- Puede comunicarse con el cliente por WhatsApp y registrar pagos y entregas.
- No puede modificar el diagnóstico técnico ni los datos técnicos de reparación cargados por el técnico, salvo que se defina un permiso administrativo específico.
- Puede consultar el estado de las órdenes para informar al cliente.

#### Ficha de cliente y acceso rápido a WhatsApp
En la pantalla de recepción, la ficha del cliente debe estar disponible como punto central de atención. Debe mostrar sus datos de contacto y permitir consultar sus órdenes asociadas.

El primer acceso de comunicación debe ser un botón visible **“Abrir WhatsApp”** junto al teléfono del cliente. Al pulsarlo, el sistema abrirá WhatsApp o WhatsApp Business en la conversación con ese número, usando el teléfono guardado en la ficha y el formato internacional correspondiente. El botón no debe enviar mensajes automáticamente: la recepcionista revisa y envía el mensaje desde WhatsApp.

Si el cliente no tiene un teléfono válido registrado, el sistema debe indicar que falta o corregir el número antes de ofrecer la apertura de WhatsApp.


## 13. Historial de equipos por cliente

Cada ficha de cliente debe mantener un **historial de todos los equipos que ingresó al taller**, no solamente la orden más reciente.

### Vista resumida en la ficha del cliente
La ficha mostrará una lista de los ingresos anteriores, con datos básicos para identificar cada equipo y su visita:
- Número de orden.
- Fecha de ingreso.
- Marca y modelo.
- Problema informado al ingresar.
- Estado actual o resultado final.
- Fecha de entrega, si corresponde.

Esta vista es un resumen para que recepción pueda reconocer rápidamente qué equipos trajo el cliente y cuándo.

### Vista completa de cada equipo / orden
Al abrir un ingreso del historial, se accederá a la ficha completa de esa orden, con toda la información registrada durante su paso por el taller, incluyendo:
- Datos completos del dispositivo e inspección de ingreso.
- Fotografías y accesorios recibidos, si se registraron.
- Problema informado por el cliente.
- Diagnóstico técnico y fallas adicionales detectadas.
- Reparaciones realizadas y repuestos utilizados.
- Presupuestos, autorizaciones y comunicaciones asociadas.
- Técnico responsable y cambios de estado.
- Pagos, señas, saldo y constancia de entrega, cuando corresponda.

Cada nuevo ingreso del mismo cliente genera una nueva orden y un nuevo registro en su historial. No se debe sobrescribir ni mezclar la información de reparaciones anteriores. El historial debe permitir abrir cualquier orden anterior para consultar exactamente qué se hizo con ese equipo.


## 14. Ingresos por garantía de trabajos realizados

Cuando un cliente vuelva porque considera que un trabajo anterior está cubierto por garantía, el sistema debe permitir registrar el ingreso como **reclamo de garantía**, sin generar una nueva orden de trabajo común ni perder el historial original.

### Búsqueda y vinculación
- Recepción busca al cliente y localiza la orden original por número de orden, teléfono, cliente o equipo.
- Se selecciona la reparación o el trabajo anterior al que corresponde el reclamo.
- El nuevo ingreso queda registrado como un **evento/visita de garantía vinculado a la orden original**. No se crea una nueva orden comercial ni se duplica el historial del equipo.
- Se conservan la fecha del reclamo, el motivo informado por el cliente, el estado físico del equipo al volver y las fotografías actuales, cuando corresponda.

### Evaluación de garantía
- El sistema muestra la fecha del trabajo original, qué reparación se realizó, qué repuestos se utilizaron y las condiciones/plazo de garantía registrados para ese trabajo.
- El técnico revisa el equipo y determina si la falla actual está relacionada con el trabajo o repuesto garantizado.
- El reclamo puede quedar como **Pendiente de evaluación**, **Garantía aprobada** o **Garantía no cubierta**, con el motivo y responsable registrados.
- No se debe aprobar automáticamente un reclamo solo porque el equipo ya tenga una reparación anterior.

### Si la garantía es aprobada
- Se registra el trabajo realizado en garantía dentro del historial de la orden original, como una intervención posterior, sin borrar ni modificar lo que se hizo inicialmente.
- Se registran diagnóstico, tareas, repuestos utilizados, técnico y fechas.
- Los costos internos y movimientos de inventario se registran para control del taller, aunque no se cobre al cliente cuando corresponda a una cobertura sin cargo.
- Se deja constancia de la devolución del equipo al cliente.

### Si la garantía no está cubierta
- Se registra el motivo de la decisión y se comunica al cliente.
- Si el cliente desea una reparación paga, se solicita su autorización y se genera una nueva orden de trabajo vinculada como antecedente a la orden original. Esa nueva reparación no debe mezclarse con el reclamo de garantía.

### Historial y trazabilidad
La ficha del cliente y la del equipo deben mostrar que hubo un reclamo de garantía, su resultado y la intervención realizada. La orden original conserva su información histórica y el reclamo queda agregado como un registro relacionado.

### Datos que deben definirse
- Plazos y condiciones de garantía por tipo de reparación y repuesto.
- Exclusiones aplicables y quién tiene autoridad para aprobar excepciones.
- Si el plazo se cuenta desde la reparación, la entrega u otra fecha acordada.

Hasta definir esos criterios, el sistema debe permitir registrar la garantía ofrecida en cada trabajo, sin imponer un plazo único para todos los servicios.
