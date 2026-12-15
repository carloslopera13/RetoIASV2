DROP TABLE IF EXISTS cancelacion;
DROP TABLE IF EXISTS vehiculo;
DROP TABLE IF EXISTS poliza;
DROP SEQUENCE IF EXISTS seq_cancelacion;

CREATE TABLE poliza (
    numero             VARCHAR(12)  PRIMARY KEY,
    tipo               VARCHAR(12)  NOT NULL,
    tomador_nombre     VARCHAR(255) NOT NULL,
    tomador_documento  VARCHAR(20)  NOT NULL,
    vigencia_desde     DATE         NOT NULL,
    vigencia_hasta     DATE         NOT NULL
);

CREATE TABLE vehiculo (
    placa           VARCHAR(6)   PRIMARY KEY,
    poliza_numero   VARCHAR(12)  NOT NULL REFERENCES poliza (numero),
    marca_linea     VARCHAR(255) NOT NULL,
    modelo          INTEGER      NOT NULL,
    prima_anual     BIGINT       NOT NULL,
    siniestro_tipo  VARCHAR(5),
    siniestro_fecha DATE
);

CREATE TABLE cancelacion (
    id                     VARCHAR(12)  PRIMARY KEY,
    placa                  VARCHAR(6)   NOT NULL REFERENCES vehiculo (placa),
    vigencia_desde         DATE         NOT NULL,
    motivo                 VARCHAR(25)  NOT NULL,
    fecha_solicitud        DATE         NOT NULL,
    fecha_efectiva         DATE         NOT NULL,
    valor_devolucion       BIGINT,
    estado                 VARCHAR(12)  NOT NULL,
    beneficiario_tipo_doc  VARCHAR(3),
    beneficiario_documento VARCHAR(128),
    beneficiario_nombre    VARCHAR(255),
    cuenta_banco           VARCHAR(40),
    cuenta_tipo            VARCHAR(10),
    cuenta_numero          VARCHAR(128),
    referencia_pago        VARCHAR(20),
    id_transferencia       VARCHAR(30),
    CONSTRAINT uk_cancelacion_placa_vigencia UNIQUE (placa, vigencia_desde)
);

CREATE INDEX idx_vehiculo_poliza ON vehiculo (poliza_numero);
CREATE INDEX idx_cancelacion_placa_fecha_solicitud ON cancelacion (placa, fecha_solicitud);

CREATE SEQUENCE seq_cancelacion START WITH 9;
