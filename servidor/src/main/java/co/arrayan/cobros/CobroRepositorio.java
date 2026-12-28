package co.arrayan.cobros;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import co.arrayan.cobros.Cobro.Estado;
import io.r2dbc.spi.Readable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

@Repository
class CobroRepositorio {

	private final DatabaseClient bd;

	CobroRepositorio(DatabaseClient bd) {
		this.bd = bd;
	}

	Flux<Cobro> listar(String cuentaId, Estado estado, Cursor desde, int limite) {
		String sql = "SELECT * FROM cobro_vigente WHERE cuenta_id = :cuenta"
				+ (estado == null ? "" : " AND estado = :estado")
				+ (desde == null ? "" : " AND (fecha_cobro, id) < (:fecha, :id)")
				+ " ORDER BY fecha_cobro DESC, id DESC LIMIT :limite";
		var consulta = bd.sql(sql).bind("cuenta", cuentaId).bind("limite", limite);
		if (estado != null) {
			consulta = consulta.bind("estado", estado.name());
		}
		if (desde != null) {
			consulta = consulta.bind("fecha", desde.fecha()).bind("id", desde.cobroId());
		}
		return consulta.map(CobroRepositorio::cobro).all();
	}

	Mono<Cobro> buscar(String cobroId) {
		return bd.sql("SELECT * FROM cobro_vigente WHERE id = :id").bind("id", cobroId).map(CobroRepositorio::cobro).one();
	}

	/** Cobros de la misma factura que siguen pendientes o quedaron detenidos. */
	Flux<Cobro> pendientesDeLaFactura(Cobro cobro) {
		return bd.sql("""
				SELECT * FROM cobro_vigente
				WHERE cuenta_id = :cuenta AND empresa_id = :empresa AND factura = :factura
				  AND estado IN ('PROGRAMADO', 'DETENIDO')
				ORDER BY fecha_cobro, id""")
			.bind("cuenta", cobro.cuentaId())
			.bind("empresa", cobro.empresaId())
			.bind("factura", cobro.factura())
			.map(CobroRepositorio::cobro)
			.all();
	}

	/** Vacío si la factura ya tenía una orden. La base de datos decide quién llegó primero. */
	Mono<OrdenNoPago> registrarOrden(Cobro cobro, String clienteId, Instant recibida, String motivo) {
		return bd.sql("""
				INSERT INTO orden_no_pago (cobro_id, cuenta_id, empresa_id, factura, cliente_id, recibida, motivo)
				VALUES (:cobro, :cuenta, :empresa, :factura, :cliente, :recibida, :motivo)
				ON CONFLICT ON CONSTRAINT orden_unica_por_factura DO NOTHING
				RETURNING id, cobro_id, cliente_id, recibida""")
			.bind("cobro", cobro.id())
			.bind("cuenta", cobro.cuentaId())
			.bind("empresa", cobro.empresaId())
			.bind("factura", cobro.factura())
			.bind("cliente", clienteId)
			.bind("recibida", recibida.atOffset(ZoneOffset.UTC))
			.bind("motivo", motivo)
			.map(CobroRepositorio::orden)
			.one();
	}

	Mono<OrdenNoPago> ordenDeLaFactura(Cobro cobro) {
		return bd.sql("""
				SELECT id, cobro_id, cliente_id, recibida FROM orden_no_pago
				WHERE cuenta_id = :cuenta AND empresa_id = :empresa AND factura = :factura""")
			.bind("cuenta", cobro.cuentaId())
			.bind("empresa", cobro.empresaId())
			.bind("factura", cobro.factura())
			.map(CobroRepositorio::orden)
			.one();
	}

	private static Cobro cobro(Readable fila) {
		return new Cobro(fila.get("id", String.class), fila.get("cuenta_id", String.class),
				fila.get("empresa_id", String.class), fila.get("empresa_nombre", String.class),
				fila.get("factura", String.class), fila.get("fecha_cobro", LocalDate.class),
				fila.get("valor", BigDecimal.class), Estado.valueOf(fila.get("estado", String.class)),
				fila.get("hora_limite", OffsetDateTime.class).toInstant());
	}

	private static OrdenNoPago orden(Readable fila) {
		return new OrdenNoPago(fila.get("id", String.class), fila.get("cobro_id", String.class),
				fila.get("cliente_id", String.class), fila.get("recibida", OffsetDateTime.class).toInstant());
	}
}
