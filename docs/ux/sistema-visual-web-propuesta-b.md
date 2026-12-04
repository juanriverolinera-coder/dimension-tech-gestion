# Sistema visual Web — Dimensión Tech
## Dirección aprobada
Propuesta B — Profesional tecnológica. Identidad principal azul, blanco y negro. El verde queda reservado exclusivamente a estados positivos confirmados.

## Tokens
- Azul principal: #1769C2; hover/acción reforzada: #0F56A6.
- Azul marino de navegación: #10243F.
- Fondo de aplicación: #F3F6FA; superficies: #FFFFFF.
- Texto principal: #17243A; texto secundario: #34445B; texto auxiliar: #718096.
- Bordes: #DCE4EE.
- Verde positivo: #16865B, con fondo #E8F6EF. No usar verde en botones primarios, navegación ni decoración.
- Tipografía: Inter, con fallback del sistema.
- Radios: 8 px en controles, 12 px en paneles y tarjetas.
- Sombras discretas, foco visible y contraste consistente.

## Reglas de interacción
1. Azul identifica acciones primarias, selección y navegación activa.
2. Neutros para acciones secundarias, datos y estados pendientes.
3. Verde solo después de una confirmación positiva del sistema.
4. Errores en rojo; advertencias y pendientes con neutros/ámbar cuando se incorporen, nunca verde.
5. Las pantallas deben priorizar lectura, tablas escaneables y formularios agrupados por tarea.
6. El backend sigue siendo la autoridad de permisos y estados; ocultar una acción en la UI no reemplaza autorización del servidor.

## Puestos y estructura Web
- Administrador: resumen transversal, accesos de configuración, usuarios, permisos y auditoría (según permisos).
- Recepción: búsqueda/alta de clientes, equipos, recepción, fotografías, orden y entrega.
- Técnico: cola de órdenes, diagnóstico, tareas, repuestos, avance y control de calidad.
- Inventario y compras: catálogo, disponibilidad física/reservada/bloqueada, mínimos, compras, recepción y proveedores.
- Caja y ventas: POS, selección de cliente/productos, pagos mixtos, comprobantes, devoluciones y caja.
- Tesorería/supervisión: cuentas, pagos, transferencias, conciliación, aprobaciones e informes.

## Alcance de esta iteración
Se incorpora la base de tokens y los patrones visuales Web, junto con un inicio de sesión que agrupa accesos disponibles por puesto. Los accesos mostrados dependen de los permisos recibidos; no se inventan métricas ni datos de operación. Los formularios transaccionales y las reglas de negocio existentes se conservan.
