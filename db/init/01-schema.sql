CREATE TABLE pedidos (
                         id VARCHAR(36) PRIMARY KEY,
                         idempotency_key VARCHAR(128) NOT NULL UNIQUE,

                         estudiante_id VARCHAR(100) NOT NULL,
                         descripcion VARCHAR(500) NOT NULL,
                         monto NUMERIC(10, 2) NOT NULL CHECK (monto > 0),
                         metodo_pago VARCHAR(20) NOT NULL,

                         estado_pago VARCHAR(30) NOT NULL,
                         venta_registrada BOOLEAN NOT NULL DEFAULT FALSE,
                         procesando BOOLEAN NOT NULL DEFAULT FALSE,
                         detalle TEXT NOT NULL,
                         creado_en TIMESTAMPTZ NOT NULL,

                         estado_preparacion VARCHAR(30) NOT NULL,
                         detalle_cocina TEXT NOT NULL,
                         envio_intentado BOOLEAN NOT NULL DEFAULT FALSE,

                         comprobante_pedido_id VARCHAR(36),
                         pago_id VARCHAR(100),
                         numero_factura VARCHAR(100),
                         comprobante_monto NUMERIC(10, 2),
                         comprobante_metodo_pago VARCHAR(20),
                         comprobante_fecha TIMESTAMPTZ,
                         comprobante_repetido BOOLEAN,

                         token_procesamiento VARCHAR(36),
                         procesamiento_hasta TIMESTAMPTZ
);