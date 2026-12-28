-- Datos de la sección 4.1, con el estado que muestra la versión actual.
-- K-408 se carga PROGRAMADO a propósito: la vista lo muestra DETENIDO por la orden N-1.
INSERT INTO cobro (id, cuenta_id, empresa_id, empresa_nombre, factura, fecha_cobro, valor, estado, inscrito_por) VALUES
('K-401', 'A-10', 'E-1', 'Energía del Norte',   '55120', '2026-12-23', 184300, 'RECHAZADO',  'C-1'),
('K-402', 'A-10', 'E-1', 'Energía del Norte',   '55120', '2027-01-04', 184300, 'PROGRAMADO', 'C-1'),
('K-403', 'A-10', 'E-1', 'Energía del Norte',   '55120', '2027-01-08', 191600, 'PROGRAMADO', 'C-1'),
('K-404', 'A-10', 'E-2', 'Gimnasio Cumbre',     '7781',  '2026-12-29', 129900, 'PROGRAMADO', 'C-2'),
('K-405', 'A-10', 'E-2', 'Gimnasio Cumbre',     '7781',  '2027-01-05', 129900, 'PROGRAMADO', 'C-2'),
('K-406', 'A-10', 'E-3', 'Colegio Los Cedros',  '55120', '2027-01-06', 980000, 'PROGRAMADO', 'C-1'),
('K-407', 'A-10', 'E-4', 'Seguros Faro',        '90233', '2026-12-22', 76500,  'DETENIDO',   'C-1'),
('K-408', 'A-10', 'E-4', 'Seguros Faro',        '90233', '2026-12-31', 79800,  'PROGRAMADO', 'C-1'),
('K-409', 'A-10', 'E-4', 'Seguros Faro',        '90871', '2027-01-07', 76500,  'PROGRAMADO', 'C-1'),
('K-410', 'A-20', 'E-1', 'Energía del Norte',   '55984', '2027-01-04', 92100,  'PROGRAMADO', 'C-3'),
('K-411', 'A-10', 'E-5', 'Telefonía Lumen',     '31007', '2026-12-28', 64000,  'PAGADO',     'C-2');

INSERT INTO orden_no_pago (id, cobro_id, cuenta_id, empresa_id, factura, cliente_id, recibida, motivo) VALUES
('N-1', 'K-407', 'A-10', 'E-4', '90233', 'C-1', '2026-12-21 10:15-05', 'Cancelé la póliza en noviembre');
