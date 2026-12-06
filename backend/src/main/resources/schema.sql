CREATE TABLE IF NOT EXISTS municipio (id INTEGER PRIMARY KEY);
INSERT INTO municipio (id) SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM municipio WHERE id = 1);

CREATE TABLE IF NOT EXISTS usuarios (
    email VARCHAR(254) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    credencial VARCHAR(36) NOT NULL,
    rol VARCHAR(20) NOT NULL
);

CREATE TABLE IF NOT EXISTS horarios (
    dia INTEGER PRIMARY KEY,
    apertura TIME NOT NULL,
    cierre TIME NOT NULL
);

CREATE TABLE IF NOT EXISTS bloqueos (
    id UUID PRIMARY KEY,
    inicio TIMESTAMP WITH TIME ZONE NOT NULL,
    fin TIMESTAMP WITH TIME ZONE NOT NULL,
    motivo VARCHAR(300) NOT NULL
);

CREATE TABLE IF NOT EXISTS reservas (
    id UUID PRIMARY KEY,
    vecino VARCHAR(254) NOT NULL REFERENCES usuarios(email),
    clave VARCHAR(128) NOT NULL,
    inicio TIMESTAMP WITH TIME ZONE NOT NULL,
    fin TIMESTAMP WITH TIME ZONE NOT NULL,
    motivo_cancelacion VARCHAR(300),
    UNIQUE (vecino, clave)
);
ALTER TABLE reservas ADD COLUMN IF NOT EXISTS gestionado_por VARCHAR(254) REFERENCES usuarios(email);
ALTER TABLE reservas ADD COLUMN IF NOT EXISTS origen VARCHAR(10) DEFAULT 'ONLINE' NOT NULL;
ALTER TABLE reservas ADD COLUMN IF NOT EXISTS bloques INTEGER;
CREATE INDEX IF NOT EXISTS reservas_clave ON reservas (clave);
CREATE INDEX IF NOT EXISTS reservas_inicio ON reservas (inicio);
CREATE INDEX IF NOT EXISTS bloqueos_inicio ON bloqueos (inicio);

CREATE TABLE IF NOT EXISTS confirmaciones_rechazadas (
    vecino VARCHAR(254) NOT NULL REFERENCES usuarios(email),
    clave VARCHAR(128) NOT NULL,
    inicio TIMESTAMP WITH TIME ZONE NOT NULL,
    motivo VARCHAR(300) NOT NULL,
    PRIMARY KEY (vecino, clave)
);
ALTER TABLE confirmaciones_rechazadas ADD COLUMN IF NOT EXISTS bloques INTEGER;
CREATE INDEX IF NOT EXISTS confirmaciones_rechazadas_clave ON confirmaciones_rechazadas (clave);

ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS alias_publico VARCHAR(32);
ALTER TABLE reservas ADD COLUMN IF NOT EXISTS partido_publico UUID UNIQUE;
ALTER TABLE reservas ADD COLUMN IF NOT EXISTS posicion_organizador INTEGER CHECK (posicion_organizador BETWEEN 1 AND 4);
ALTER TABLE confirmaciones_rechazadas ADD COLUMN IF NOT EXISTS posicion_organizador INTEGER;
CREATE TABLE IF NOT EXISTS plazas_partido (
    partido UUID NOT NULL REFERENCES reservas(partido_publico) ON DELETE CASCADE,
    posicion INTEGER NOT NULL CHECK (posicion BETWEEN 1 AND 4),
    usuario VARCHAR(254) NOT NULL REFERENCES usuarios(email),
    PRIMARY KEY (partido, posicion),
    UNIQUE (partido, usuario)
);
CREATE INDEX IF NOT EXISTS plazas_usuario ON plazas_partido(usuario, partido);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS nombre VARCHAR(100);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS apellidos VARCHAR(150);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS telefono VARCHAR(15);

ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS recuperacion_hash VARCHAR(64) UNIQUE;
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS recuperacion_expira TIMESTAMP WITH TIME ZONE;

ALTER TABLE reservas ADD COLUMN IF NOT EXISTS tipo_partido VARCHAR(12);
ALTER TABLE confirmaciones_rechazadas ADD COLUMN IF NOT EXISTS tipo_partido VARCHAR(12);
UPDATE reservas SET tipo_partido = 'AMISTOSO' WHERE partido_publico IS NOT NULL AND tipo_partido IS NULL;
UPDATE confirmaciones_rechazadas SET tipo_partido = 'AMISTOSO' WHERE posicion_organizador IS NOT NULL AND tipo_partido IS NULL;
