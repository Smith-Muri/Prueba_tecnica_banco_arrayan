-- Cuenta empresarial A-90 con 20.000 cobros y 1.000 órdenes. Se puede ejecutar varias veces.
DELETE FROM orden_no_pago WHERE cuenta_id = 'A-90';
DELETE FROM cobro WHERE cuenta_id = 'A-90';

-- 10.000 facturas con dos presentaciones cada una, entre enero de 2026 y enero de 2027.
INSERT INTO cobro (id, cuenta_id, empresa_id, empresa_nombre, factura, fecha_cobro, valor, estado, inscrito_por)
SELECT 'P-' || n, 'A-90', 'E-' || (100 + f % 200), 'Proveedor ' || (100 + f % 200), f::text, fecha, 50000 + f,
       CASE WHEN fecha > date '2026-12-28' THEN 'PROGRAMADO' WHEN n % 20 = 0 THEN 'RECHAZADO' ELSE 'PAGADO' END, 'C-90'
FROM (SELECT n, n % 10000 AS f, date '2027-01-31' - (n % 390) AS fecha FROM generate_series(1, 20000) n) g;

INSERT INTO orden_no_pago (cobro_id, cuenta_id, empresa_id, factura, cliente_id, recibida, motivo)
SELECT DISTINCT ON (empresa_id, factura) id, cuenta_id, empresa_id, factura, 'C-90', timestamptz '2026-12-01 09:00-05', 'Orden generada para la carga'
FROM cobro WHERE cuenta_id = 'A-90' AND estado = 'PROGRAMADO' ORDER BY empresa_id, factura, id LIMIT 1000;

ANALYZE cobro;
ANALYZE orden_no_pago;
