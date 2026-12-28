CREATE TABLE cobro (
    id             text PRIMARY KEY,
    cuenta_id      text           NOT NULL,
    empresa_id     text           NOT NULL,
    empresa_nombre text           NOT NULL,
    factura        text           NOT NULL,
    fecha_cobro    date           NOT NULL,
    valor          numeric(15, 2) NOT NULL CHECK (valor > 0),
    estado         text           NOT NULL CHECK (estado IN ('PROGRAMADO', 'PAGADO', 'RECHAZADO', 'DETENIDO')),
    inscrito_por   text           NOT NULL
);

CREATE INDEX cobro_listado ON cobro (cuenta_id, fecha_cobro DESC, id DESC);
CREATE INDEX cobro_factura ON cobro (cuenta_id, empresa_id, factura);

CREATE SEQUENCE orden_no_pago_seq START 2;

CREATE TABLE orden_no_pago (
    id         text PRIMARY KEY DEFAULT 'N-' || nextval('orden_no_pago_seq'),
    cobro_id   text        NOT NULL REFERENCES cobro (id),
    cuenta_id  text        NOT NULL,
    empresa_id text        NOT NULL,
    factura    text        NOT NULL,
    cliente_id text        NOT NULL,
    recibida   timestamptz NOT NULL,
    motivo     text        NOT NULL CHECK (char_length(motivo) BETWEEN 10 AND 200),
    -- La orden es sobre la factura. Esta restricción resuelve la carrera entre titulares.
    CONSTRAINT orden_unica_por_factura UNIQUE (cuenta_id, empresa_id, factura)
);

-- Única definición de la hora límite y del estado que ve el cliente.
-- Una orden también cubre los cobros de la misma factura que la empresa presente después.
-- El motor de cobros debe leer de aquí, no de la tabla cobro.
CREATE VIEW cobro_vigente AS
SELECT c.id,
       c.cuenta_id,
       c.empresa_id,
       c.empresa_nombre,
       c.factura,
       c.fecha_cobro,
       c.valor,
       l.hora_limite,
       CASE WHEN c.estado = 'PROGRAMADO' AND o.recibida <= l.hora_limite THEN 'DETENIDO' ELSE c.estado END AS estado
FROM cobro c
CROSS JOIN LATERAL (
    SELECT (c.fecha_cobro - 1 + time '20:00') AT TIME ZONE 'America/Bogota' AS hora_limite
) l
LEFT JOIN orden_no_pago o
    ON o.cuenta_id = c.cuenta_id AND o.empresa_id = c.empresa_id AND o.factura = c.factura;
