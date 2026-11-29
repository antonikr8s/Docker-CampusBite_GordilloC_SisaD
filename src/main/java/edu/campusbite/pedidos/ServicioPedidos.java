package edu.campusbite.pedidos;

import edu.campusbite.common.dto.ComprobantePago;
import edu.campusbite.common.dto.SolicitudPago;
import edu.campusbite.common.dto.PedidoCocina;
import edu.campusbite.common.rmi.OperacionRechazadaException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.server.ResponseStatusException;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;
import static edu.campusbite.pedidos.VistaPedido.EstadoPago.*;
import edu.campusbite.pedidos.VistaPedido.EstadoPreparacion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
// --------------------- DAVID ---------
@Service
public class ServicioPedidos {

    private final Semaphore llamadasDisponibles = new Semaphore(8);
    private final ClientesRmi clientes;
    private final boolean cocinaHabilitada;



    private final RepositorioPedidos repositorio;


    private static final Logger log = LoggerFactory.getLogger(ServicioPedidos.class);

    public ServicioPedidos(
            ClientesRmi clientes,
            RepositorioPedidos repositorio,
            @Value("${campusbite.cocina.habilitada:false}")
            boolean cocinaHabilitada) {

        this.clientes = clientes;
        this.repositorio = repositorio;
        this.cocinaHabilitada = cocinaHabilitada;
    }

    public record Resultado(VistaPedido pedido, boolean nuevo) { }


    //Validar la clave.
    //Preparar el pedido inicial.
    //Intentar insertarlo.
    //Recuperar el pedido asociado a esa clave.
    //Comprobar que los datos coincidan.

    //Procesar si acaba de crearse
    public Resultado crear(String clave, SolicitudPedido solicitud) {
        if (clave == null || clave.isBlank() || clave.length() > 128) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key es obligatorio y debe tener entre 1 y 128 caracteres"
            );
        }

        VistaPedido candidato = new VistaPedido(
                UUID.randomUUID().toString(),
                solicitud,
                PENDIENTE_PAGO,
                false,
                false,
                "Pendiente de confirmar pago",
                null,
                Instant.now(),
                cocinaHabilitada
                        ? EstadoPreparacion.PENDIENTE_ENVIO
                        : EstadoPreparacion.PENDIENTE_INTEGRACION,
                cocinaHabilitada
                        ? "Se enviara cuando se confirme el pago"
                        : "Integracion con Cocina desactivada"
        );
        // EN SQL SE HACE LA VALIDACION SI ES NUEVO LA CLAVE
        boolean nuevo = repositorio.insertarNuevo(clave, candidato);

        VistaPedido pedido = repositorio.buscarPorClave(clave)
                .orElseThrow(() -> new IllegalStateException(
                        "No se pudo recuperar el pedido registrado"
                ));

        if (!pedido.solicitud().equals(solicitud)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency-Key ya utilizado con otro contenido"
            );
        }

        if (nuevo) {
            procesar(pedido.id());

            pedido = repositorio.buscarPorId(pedido.id())
                    .orElseThrow(() -> new IllegalStateException(
                            "No se pudo recuperar el pedido procesado"
                    ));
        }

        return new Resultado(pedido, nuevo);
    }
    public VistaPedido consultar(String id) {
        return buscar(id);
    }

    public VistaPedido reintentar(String id) {
        buscar(id);
        procesar(id);
        return buscar(id);
    }

    public boolean marcarListo(String id)
            throws OperacionRechazadaException {

        if (id == null || id.isBlank()) {
            throw new OperacionRechazadaException(
                    "Pedido no encontrado"
            );
        }

        boolean actualizado = repositorio.marcarListo(id);

        if (actualizado) {
            return true;
        }

        VistaPedido pedido = repositorio.buscarPorId(id)
                .orElseThrow(() -> new OperacionRechazadaException(
                        "Pedido no encontrado"
                ));

        if (pedido.estadoPreparacion() == EstadoPreparacion.LISTO) {
            return false;
        }

        throw new OperacionRechazadaException(
                "El pedido no tiene un envio valido a Cocina"
        );
    }

    private VistaPedido buscar(String id) {
        if (id == null || id.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Pedido no encontrado"
            );
        }

        return repositorio.buscarPorId(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Pedido no encontrado"
                ));
    }


    private void procesar(String id) {
        if (!llamadasDisponibles.tryAcquire()) {
            return;
        }

        String token = UUID.randomUUID().toString();
        boolean reservado = false;

        try {
            reservado = repositorio.reservarProcesamiento(id, token);

            if (!reservado) {
                return;
            }

            VistaPedido pedido = repositorio.buscarPorId(id)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Pedido no encontrado"
                    ));

            boolean trabajoPendiente =
                    pedido.estadoPago() == PENDIENTE_PAGO
                            || !pedido.ventaRegistrada()
                            || pedido.estadoPreparacion()
                            == EstadoPreparacion.PENDIENTE_ENVIO;

            if (pedido.estadoPago() == RECHAZADO || !trabajoPendiente) {
                return;
            }

            if (!repositorio.guardarDetalle(id, token, "Procesando")) {
                return;
            }

            ComprobantePago pago = pedido.comprobante();

            if (pago == null) {
                if (!repositorio.renovarReserva(id, token)) {
                    return;
                }

                SolicitudPedido solicitud = pedido.solicitud();

                pago = clientes.pagar(new SolicitudPago(
                        id,
                        solicitud.monto(),
                        solicitud.metodoPago()
                ));

                if (!repositorio.guardarPago(id, token, pago)) {
                    return;
                }
            }

            if (!pedido.ventaRegistrada()) {
                if (!repositorio.renovarReserva(id, token)) {
                    return;
                }

                try {
                    clientes.registrarVenta(pago);

                    if (!repositorio.confirmarVenta(id, token)) {
                        return;
                    }
                } catch (RemoteException | NotBoundException e) {
                    boolean guardado = repositorio.guardarDetalle(
                            id,
                            token,
                            "Pago confirmado; registro de venta pendiente. "
                                    + "Reintente este mismo pedido"
                    );

                    if (!guardado) {
                        return;
                    }
                }
            }

            enviarACocina(id, token);

        } catch (OperacionRechazadaException e) {
            repositorio.rechazarPago(id, token, e.getMessage());

        } catch (RemoteException | NotBoundException e) {
            repositorio.guardarDetalle(
                    id,
                    token,
                    "Comunicacion sin confirmar: la operacion pudo completarse. "
                            + "Reintente este mismo pedido"
            );

        } catch (RuntimeException e) {
            if (reservado) {
                try {
                    repositorio.guardarDetalle(
                            id,
                            token,
                            "Error interno inesperado; requiere revision. "
                                    + "El comprobante existente se conserva"
                    );
                } catch (RuntimeException errorGuardado) {
                    e.addSuppressed(errorGuardado);
                }
            }

            log.error("Error inesperado procesando pedido " + id, e);
            throw e;

        } finally {
            try {
                if (reservado) {
                    repositorio.liberarReserva(id, token);
                }
            } finally {
                llamadasDisponibles.release();
            }
        }
    }
    private void enviarACocina(String id, String token) {
        if (!cocinaHabilitada) {
            return;
        }

        VistaPedido pedido = repositorio.buscarPorId(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Pedido no encontrado"
                ));

        if (pedido.estadoPreparacion()
                != EstadoPreparacion.PENDIENTE_ENVIO) {
            return;
        }

        if (!repositorio.renovarReserva(id, token)) {
            return;
        }

        if (!repositorio.registrarIntentoCocina(id, token)) {
            return;
        }

        SolicitudPedido solicitud = pedido.solicitud();

        try {
            clientes.enviarACocina(new PedidoCocina(
                    id,
                    solicitud.estudianteId(),
                    solicitud.descripcion(),
                    solicitud.monto(),
                    pedido.creadoEn()
            ));

            repositorio.guardarPreparacion(
                    id,
                    token,
                    EstadoPreparacion.RECIBIDO,
                    "Cocina confirmo la recepcion"
            );

        } catch (OperacionRechazadaException e) {
            repositorio.guardarPreparacion(
                    id,
                    token,
                    EstadoPreparacion.RECHAZADO,
                    "Cocina rechazo el pedido: " + e.getMessage()
            );

        } catch (RemoteException | NotBoundException e) {
            repositorio.guardarPreparacion(
                    id,
                    token,
                    EstadoPreparacion.PENDIENTE_ENVIO,
                    "Recepcion de Cocina sin confirmar; "
                            + "reintente el mismo pedido"
            );
        }
    }
}
