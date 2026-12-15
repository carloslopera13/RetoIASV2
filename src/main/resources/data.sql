INSERT INTO poliza VALUES ('AU-310045', 'individual', 'Mariana Ospina Vélez', 'CC 1036625417', DATE '2026-03-01', DATE '2027-02-28');
INSERT INTO poliza VALUES ('AU-310392', 'individual', 'Jorge Iván Cardona Ruiz', 'CC 70558213', DATE '2026-01-10', DATE '2027-01-09');
INSERT INTO poliza VALUES ('AU-311208', 'individual', 'Daniela Henao Mesa', 'CC 1152448901', DATE '2026-07-01', DATE '2027-06-30');
INSERT INTO poliza VALUES ('FL-420017', 'flota', 'Expreso Cafetero de Carga S.A.S.', 'NIT 900733514', DATE '2026-02-01', DATE '2027-01-31');
INSERT INTO poliza VALUES ('FL-420388', 'flota', 'Distribuidora Antioqueña de Alimentos S.A.', 'NIT 890912773', DATE '2026-06-15', DATE '2027-06-14');

INSERT INTO vehiculo VALUES ('GQT418', 'AU-310045', 'Toyota Corolla Cross XEI', 2024, 3285000, NULL, NULL);
INSERT INTO vehiculo VALUES ('JNV562', 'AU-310392', 'Kia Picanto Zenith', 2022, 1642500, 'PTD', DATE '2026-08-03');
INSERT INTO vehiculo VALUES ('LDK907', 'AU-311208', 'Volkswagen T-Cross Comfortline', 2023, 2920000, 'PPD', DATE '2026-09-12');
INSERT INTO vehiculo VALUES ('SNR204', 'FL-420017', 'International HV613', 2021, 9855000, NULL, NULL);
INSERT INTO vehiculo VALUES ('SNR377', 'FL-420017', 'Chevrolet FRR', 2020, 5110000, 'HURTO', DATE '2026-10-02');
INSERT INTO vehiculo VALUES ('TXB150', 'FL-420388', 'JAC N721', 2023, 4380000, NULL, NULL);
INSERT INTO vehiculo VALUES ('TXB611', 'FL-420388', 'Hyundai HD78', 2019, 3650000, NULL, NULL);

INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, fecha_efectiva, valor_devolucion, estado)
VALUES ('C-26-0001', 'GQT418', DATE '2026-03-01', 'SOLICITUD_TOMADOR', DATE '2026-06-10', DATE '2026-06-10', 2138400, 'PAGADA');
