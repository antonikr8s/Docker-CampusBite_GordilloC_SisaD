package edu.campusbite.pedidos;

import edu.campusbite.common.dto.ComprobantePago;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;

@Repository
public class RepositorioPedidos {

    private final JdbcTemplate jdbc;

    public RepositorioPedidos(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean insertarNuevo(String clave, VistaPedido pedido) {
        String sql = """
                INSERT INTO pedidos (
                    id,
                    idempotency_key,
                    estudiante_id,
                    descripcion,
                    monto,
                    metodo_pago,
                    estado_pago,
                    venta_registrada,
                    procesando,
                    detalle,
                    creado_en,
                    estado_preparacion,
                    detalle_cocina
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (idempotency_key) DO NOTHING
                """;

        SolicitudPedido solicitud = pedido.solicitud();

        int insertados = jdbc.update(
                sql,
                pedido.id(),
                clave,
                solicitud.estudianteId(),
                solicitud.descripcion(),
                solicitud.monto(),
                solicitud.metodoPago(),
                pedido.estadoPago().name(),
                pedido.ventaRegistrada(),
                pedido.procesando(),
                pedido.detalle(),
                Timestamp.from(pedido.creadoEn()),
                pedido.estadoPreparacion().name(),
                pedido.detalleCocina()
        );

        return insertados == 1;
    }
//recuperar el pedido cuando una solicitud repita la clave de idempotencia
    public Optional<VistaPedido> buscarPorClave(String clave) {
        String sql = """
        SELECT *,
               (
                   procesando
                   AND token_procesamiento IS NOT NULL
                   AND procesamiento_hasta > CURRENT_TIMESTAMP
               ) AS procesando_vigente
        FROM pedidos
            WHERE idempotency_key = ?
            """;

        return jdbc.query(sql, this::mapearFila, clave)
                .stream()
                .findFirst();
    }
//GET /pedidos/{id} desde cualquiera de las dos réplicas.
    public Optional<VistaPedido> buscarPorId(String id) {
        String sql = """
            SELECT *,
                   (
                       procesando
                       AND token_procesamiento IS NOT NULL
                       AND procesamiento_hasta > CURRENT_TIMESTAMP
                   ) AS procesando_vigente
            FROM pedidos
            WHERE id = ?
            """;

        return jdbc.query(sql, this::mapearFila, id)
                .stream()
                .findFirst();
    }
//modificar la fila si está libre o su reserva venció.
    public boolean reservarProcesamiento(String id, String token) {
        String sql = """
            UPDATE pedidos
            SET procesando = TRUE,
                token_procesamiento = ?,
                procesamiento_hasta =
                    CURRENT_TIMESTAMP + INTERVAL '60 seconds'
            WHERE id = ?
              AND (
                  token_procesamiento IS NULL
                  OR procesamiento_hasta <= CURRENT_TIMESTAMP
              )
            """;

        return jdbc.update(sql, token, id) == 1;
    }
    //Solo permite renovar al intento que todavía conserva una reserva vigente.
    // Si devuelve false, ese intento deberá detener su procesamiento.
    public boolean renovarReserva(String id, String token) {
        String sql = """
            UPDATE pedidos
            SET procesamiento_hasta =
                    CURRENT_TIMESTAMP + INTERVAL '60 seconds'
            WHERE id = ?
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(sql, id, token) == 1;
    }


//La condición del token evita que un procesamiento antiguo libere la reserva de otro.
    public void liberarReserva(String id, String token) {
        String sql = """
            UPDATE pedidos
            SET procesando = FALSE,
                token_procesamiento = NULL,
                procesamiento_hasta = NULL
            WHERE id = ?
              AND token_procesamiento = ?
            """;

        jdbc.update(sql, id, token);
    }

//ejecutará inmediatamente después de recibir el comprobante por RMI.
    //Guarda sus datos antes de continuar hacia Administración.
    public boolean guardarPago(
            String id,
            String token,
            ComprobantePago pago) {

        String sql = """
            UPDATE pedidos
            SET estado_pago = 'PAGADO',
                detalle = 'Pago confirmado; registrando venta',
                comprobante_pedido_id = ?,
                pago_id = ?,
                numero_factura = ?,
                comprobante_monto = ?,
                comprobante_metodo_pago = ?,
                comprobante_fecha = ?,
                comprobante_repetido = ?
            WHERE id = ?
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        int actualizados = jdbc.update(
                sql,
                pago.pedidoId(),
                pago.pagoId(),
                pago.numeroFactura(),
                pago.monto(),
                pago.metodoPago(),
                Timestamp.from(pago.fecha()),
                pago.repetido(),
                id,
                token
        );

        return actualizados == 1;
    }


//confirma que Administración aceptó la venta
    public boolean confirmarVenta(String id, String token) {
        String sql = """
            UPDATE pedidos
            SET venta_registrada = TRUE,
                detalle = 'Pago y venta registrados'
            WHERE id = ?
              AND estado_pago = 'PAGADO'
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(sql, id, token) == 1;
    }


// PARTE DE COCINA

//registrar que se intentará enviar el pedido.
    public boolean registrarIntentoCocina(String id, String token) {
        String sql = """
            UPDATE pedidos
            SET envio_intentado = TRUE
            WHERE id = ?
              AND estado_pago = 'PAGADO'
              AND estado_preparacion = 'PENDIENTE_ENVIO'
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(sql, id, token) == 1;
    }

//metodo que guarda el resultado del envio

    public boolean guardarPreparacion(
            String id,
            String token,
            VistaPedido.EstadoPreparacion estado,
            String detalle) {

        if (estado != VistaPedido.EstadoPreparacion.RECIBIDO
                && estado != VistaPedido.EstadoPreparacion.PENDIENTE_ENVIO
                && estado != VistaPedido.EstadoPreparacion.RECHAZADO) {
            throw new IllegalArgumentException(
                    "Estado invalido para el resultado del envio a Cocina"
            );
        }

        String sql = """
            UPDATE pedidos
            SET estado_preparacion =
                    CASE
                        WHEN estado_preparacion = 'LISTO'
                            THEN estado_preparacion
                        ELSE ?
                    END,
                detalle_cocina =
                    CASE
                        WHEN estado_preparacion = 'LISTO'
                            THEN detalle_cocina
                        ELSE ?
                    END
            WHERE id = ?
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(
                sql,
                estado.name(),
                detalle,
                id,
                token
        ) == 1;
    }

//llamada RMI de Cocina
    public boolean marcarListo(String id) {
        String sql = """
                UPDATE pedidos
                SET estado_preparacion = 'LISTO',
                    detalle_cocina =
                        'Cocina confirmo que el     pedido esta listo'
                WHERE id = ?
                  AND estado_pago = 'PAGADO'
                  AND envio_intentado = TRUE
                  AND estado_preparacion <> 'RECHAZADO'
                  AND estado_preparacion <> 'LISTO'
                """;

        return jdbc.update(sql, id) == 1;
    }

// GUARDAR DETALLE

    public boolean guardarDetalle(
            String id,
            String token,
            String detalle) {

        String sql = """
            UPDATE pedidos
            SET detalle = ?
            WHERE id = ?
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(sql, detalle, id, token) == 1;
    }


    //GUARDAR RECHAZO DE PAGO

    public boolean rechazarPago(
            String id,
            String token,
            String detalle) {

        String sql = """
            UPDATE pedidos
            SET estado_pago = 'RECHAZADO',
                detalle = ?
            WHERE id = ?
              AND pago_id IS NULL
              AND token_procesamiento = ?
              AND procesamiento_hasta > CURRENT_TIMESTAMP
            """;

        return jdbc.update(sql, detalle, id, token) == 1;
    }





























// metodo para convertir una fila SQL en VISTA PEDIDO (FORMATO API)
    private VistaPedido mapearFila(ResultSet fila, int numeroFila)
            throws SQLException {

        SolicitudPedido solicitud = new SolicitudPedido(
                fila.getString("estudiante_id"),
                fila.getString("descripcion"),
                fila.getBigDecimal("monto"),
                fila.getString("metodo_pago")
        );

        ComprobantePago comprobante = null;

        if (fila.getString("pago_id") != null) {
            comprobante = new ComprobantePago(
                    fila.getString("comprobante_pedido_id"),
                    fila.getString("pago_id"),
                    fila.getString("numero_factura"),
                    fila.getBigDecimal("comprobante_monto"),
                    fila.getString("comprobante_metodo_pago"),
                    fila.getTimestamp("comprobante_fecha").toInstant(),
                    fila.getBoolean("comprobante_repetido")
            );
        }

        return new VistaPedido(
                fila.getString("id"),
                solicitud,
                VistaPedido.EstadoPago.valueOf(
                        fila.getString("estado_pago")
                ),
                fila.getBoolean("venta_registrada"),
                fila.getBoolean("procesando_vigente"),
                fila.getString("detalle"),
                comprobante,
                fila.getTimestamp("creado_en").toInstant(),
                VistaPedido.EstadoPreparacion.valueOf(
                        fila.getString("estado_preparacion")
                ),
                fila.getString("detalle_cocina")
        );
    }
}