package co.arrayan.cobros;

import java.time.Instant;

/** No lleva el motivo: después de guardarlo, ninguna operación lo necesita. */
record OrdenNoPago(String id, String cobroId, String clienteId, Instant recibida) {
}
