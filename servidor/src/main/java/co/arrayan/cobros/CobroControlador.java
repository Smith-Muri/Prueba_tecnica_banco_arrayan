package co.arrayan.cobros;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import co.arrayan.cobros.Cobro.Estado;
import co.arrayan.cobros.CobroServicio.Resultado;
import co.arrayan.cobros.Propiedades.Cliente;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class CobroControlador {

	private static final int TAMANO_MAXIMO = 100;

	private final CobroServicio servicio;

	private final Propiedades propiedades;

	CobroControlador(CobroServicio servicio, Propiedades propiedades) {
		this.servicio = servicio;
		this.propiedades = propiedades;
	}

	/** horaServidor permite al cliente calcular cuánto falta sin confiar en el reloj del equipo. */
	record PaginaRespuesta(String cuentaTerminaEn, Instant horaServidor, List<CobroRespuesta> cobros, String siguienteCursor) {
	}

	record CobroRespuesta(String cobroId, String empresa, String factura, LocalDate fecha, BigDecimal valor,
			Estado estado, boolean puedeDetenerse, Instant horaLimite) {
	}

	record OrdenSolicitud(String motivo) {

		@Override
		public String toString() {
			return "OrdenSolicitud[motivo=***]";
		}
	}

	record CobroAfectado(String cobroId, LocalDate fecha) {
	}

	/** noDetenidos son cobros de la misma factura cuya hora límite ya había pasado: se van a ejecutar. */
	record OrdenRespuesta(String ordenId, String empresa, String factura, Instant recibida, boolean yaExistia,
			boolean registradaPorOtroTitular, List<CobroAfectado> detenidos, List<CobroAfectado> noDetenidos) {
	}

	@GetMapping("/cuentas/{cuentaId}/cobros")
	Mono<PaginaRespuesta> consultar(@AuthenticationPrincipal Cliente cliente, @PathVariable String cuentaId,
			@RequestParam(required = false) Estado estado, @RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int tamano) {
		if (tamano < 1 || tamano > TAMANO_MAXIMO) {
			throw ErrorNegocio.solicitudInvalida("El tamaño de página debe estar entre 1 y " + TAMANO_MAXIMO + ".");
		}
		Cursor desde = cursor == null ? null : Cursor.decodificar(cursor);
		return servicio.consultar(cliente, cuentaId, estado, desde, tamano)
			.map(pagina -> new PaginaRespuesta(propiedades.ultimosDigitos(cuentaId), pagina.ahora(),
					pagina.cobros().stream().map(c -> respuesta(c, pagina.ahora())).toList(),
					pagina.siguiente() == null ? null : pagina.siguiente().codificar()));
	}

	/** 201 si crea la orden; 200 si la factura ya estaba detenida, así que reintentar es seguro. */
	@PostMapping("/cobros/{cobroId}/ordenes-no-pago")
	Mono<ResponseEntity<OrdenRespuesta>> detener(@AuthenticationPrincipal Cliente cliente, @PathVariable String cobroId,
			@RequestBody OrdenSolicitud solicitud) {
		return servicio.detener(cliente, cobroId, solicitud.motivo())
			.map(r -> ResponseEntity.status(r.creada() ? HttpStatus.CREATED : HttpStatus.OK).body(respuesta(r, cliente)));
	}

	private static CobroRespuesta respuesta(Cobro c, Instant ahora) {
		return new CobroRespuesta(c.id(), c.empresa(), c.factura(), c.fecha(), c.valor(), c.estado(),
				c.puedeDetenerse(ahora), c.horaLimite());
	}

	private static OrdenRespuesta respuesta(Resultado r, Cliente cliente) {
		return new OrdenRespuesta(r.orden().id(), r.cobro().empresa(), r.cobro().factura(), r.orden().recibida(),
				!r.creada(), !r.orden().clienteId().equals(cliente.id()), afectados(r, Estado.DETENIDO),
				afectados(r, Estado.PROGRAMADO));
	}

	private static List<CobroAfectado> afectados(Resultado r, Estado estado) {
		return r.cobrosDeLaFactura()
			.stream()
			.filter(c -> c.estado() == estado)
			.map(c -> new CobroAfectado(c.id(), c.fecha()))
			.toList();
	}
}
