# Incidente del 15 de diciembre de 2026

**Resumen:** el servidor enviaba cada cobro ejecutado a todas las sesiones y el navegador descartaba los ajenos. Se saturó la red, lo pendiente llenó la memoria y las réplicas se reiniciaron. Los 270.000 cobros se ejecutaron sin errores.

## Línea de tiempo

| Hora | Hecho |
|---|---|
| 9 dic, 21:00 | Se publican los resultados en vivo (portal 3.3.0 y API 4.0.0) |
| 15 dic, 07:00 | Empieza la ejecución: 150 cobros/s, con 6.000 sesiones en 2 réplicas |
| 07:00:25 | La red llega al 99 % |
| 07:01:15 | Primer `OutOfMemoryError`; los navegadores reintentan y repiten la consulta |
| 07:12 | Operaciones sube el heap de 4 a 8 GB; a las 07:14:40 vuelve a agotarse |
| 07:26 | El portal vuelve a 3.2.0; a las 07:28 la red baja al 6 % y el p95 a 70 ms |

## Causa raíz: la API no filtra los eventos por cuenta

- **Generado por réplica:** 3.000 sesiones × 150 eventos/s × 400 bytes = 180 MB/s = **1,44 Gbps, con una red de 1 Gbps**.
- **Acumulado:** se generaban 900.000 eventos/s y salían 619.000. El resto llenaba 56 MB/s por réplica: justo lo que explica el paso del 22 % al 78 % del heap en 40 s.
- **Desperdicio:** la traza c41d recibió 6.190 eventos en un minuto y descartó 6.189.
- **Agravantes:** colas sin límite (81 % del heap) y reconexión fija cada 3 s, que con 6.000 sesiones produce unas 2.000 consultas/s.
- **Privacidad:** los navegadores recibieron cobros ajenos. Debe evaluarlo protección de datos.

## Hipótesis descartadas

| Hipótesis | Evidencia en contra |
|---|---|
| Base de datos | CPU 46 %, consultas de 4 ms, sin bloqueos |
| Pool pequeño | Pasó de 40 a 80 y el p95 siguió en 2.700 ms |
| Poco heap | Duplicarlo solo retrasó la caída |
| Latencia de red | 12 ms y 0 % de pérdida; faltó capacidad |

## Respuesta a Operaciones: no publicar 3.3.0

El 10 de diciembre no probó nada: hubo 2.000 sesiones por réplica y 50 cobros/s, **4,5 veces menos carga**.

| Con 4 réplicas de 8 GB | Red por réplica |
|---|---|
| 30 dic, carga del día 15 | 72 %; si cae una réplica, 96 % |
| Desde el 8 ene: 12.000 sesiones y 300 cobros/s | **288 %**: 8 GB se llenan en unos 30 s |

Podría pasar el 30 sin margen, pero fallaría en enero: duplicar clientes y cobros **cuadruplica** el tráfico. Y seguiría enviando datos ajenos.

## Contención
Mantener el portal 3.2.0, que el 30 de noviembre atendió 5.900 sesiones con la red al 6 %, y deshabilitar el canal en vivo de la API 4.0.0, que sigue desplegada.

## Corrección permanente
1. Filtrar en el servidor por las cuentas de la sesión autenticada: con dos titulares conectados por cuenta, 300 cobros/s suman 0,24 MB/s en total.
2. Limitar la cola de cada sesión; si se llena, cerrar la conexión y volver a consultar.
3. Reconectar con espera creciente y aleatoria.
4. Antes de publicar, probar 12.000 sesiones y 300 cobros/s con una réplica caída. Alertar si la red pasa del 60 %.
