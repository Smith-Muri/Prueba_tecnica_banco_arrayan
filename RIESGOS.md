# Riesgos técnicos

## 1. El motor cobra una factura detenida

- **Probabilidad:** media. El motor no forma parte de este corte y hoy puede leer la tabla `cobro`, donde K-408 sigue PROGRAMADO.
- **Impacto:** alto. Se descuenta dinero que el cliente ordenó no pagar: son las quejas de noviembre.
- **Mitigación:** el motor debe leer la vista `cobro_vigente`. Quitarle el permiso de lectura sobre `cobro` y probar la integración con K-408 antes de publicar.
- **Señal de alerta:** esta consulta, ejecutada al terminar cada jornada, devuelve alguna fila.

```sql
SELECT v.id FROM cobro_vigente v
JOIN orden_no_pago o USING (cuenta_id, empresa_id, factura)
WHERE v.estado = 'PAGADO' AND o.recibida <= v.hora_limite;
```

## 2. La consulta no soporta el pico de las 7:00 a. m.

- **Probabilidad:** media. Medí entre 755 y 1.332 consultas/s en un solo equipo. En el incidente llegaron 1.900/s, y desde el 8 de enero se duplican los clientes.
- **Impacto:** alto. El portal deja de responder justo los días 15 y 30.
- **Mitigación:** repetir la medición en un ambiente igual a producción, con dos réplicas y al menos 3.800 consultas/s, antes del 8 de enero. Si no alcanza, agregar réplicas y revisar el tamaño del pool.
- **Señal de alerta:** p95 de `GET /cobros` mayor que 300 ms, o solicitudes en espera de una conexión durante más de un minuto.

## 3. El cliente cree que detuvo el cobro y la orden nunca llegó

- **Probabilidad:** media. La orden espera 10 segundos en el navegador; si se cierra la página o se apaga el equipo, no se envía.
- **Impacto:** alto para ese cliente: se le cobra y vuelve a quejarse.
- **Mitigación:** la pantalla dice que el cobro todavía no está detenido, el navegador pide confirmación al salir y el cliente puede enviar sin esperar. «Detenido» solo aparece cuando el Banco confirma.
- **Señal de alerta:** quejas por cobros sin orden registrada, o aumento de respuestas `HORA_LIMITE_VENCIDA` entre las 7:55 y las 8:05 p. m.
