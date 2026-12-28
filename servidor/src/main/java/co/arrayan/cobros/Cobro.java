package co.arrayan.cobros;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Fila de la vista cobro_vigente: el estado ya tiene en cuenta las órdenes de no pago. */
record Cobro(String id, String cuentaId, String empresaId, String empresa, String factura, LocalDate fecha,
		BigDecimal valor, Estado estado, Instant horaLimite) {

	enum Estado {
		PROGRAMADO, PAGADO, RECHAZADO, DETENIDO
	}

	/** A las 8:00:00 p. m. exactas todavía se puede; un instante después, no. */
	boolean puedeDetenerse(Instant ahora) {
		return estado == Estado.PROGRAMADO && !ahora.isAfter(horaLimite);
	}
}
