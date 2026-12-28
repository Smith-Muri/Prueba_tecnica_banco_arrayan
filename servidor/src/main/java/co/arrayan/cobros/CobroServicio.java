package co.arrayan.cobros;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import co.arrayan.cobros.Cobro.Estado;
import co.arrayan.cobros.Propiedades.Cliente;
import reactor.core.publisher.Mono;

import org.springframework.stereotype.Service;

@Service
class CobroServicio {

	private final CobroRepositorio repositorio;

	private final Clock reloj;

	CobroServicio(CobroRepositorio repositorio, Clock reloj) {
		this.repositorio = repositorio;
		this.reloj = reloj;
	}

	record Pagina(List<Cobro> cobros, Cursor siguiente, Instant ahora) {
	}

	record Resultado(OrdenNoPago orden, boolean creada, Cobro cobro, List<Cobro> cobrosDeLaFactura) {
	}

	Mono<Pagina> consultar(Cliente cliente, String cuentaId, Estado estado, Cursor desde, int tamano) {
		if (!cliente.cuentas().contains(cuentaId)) {
			return Mono.error(ErrorNegocio.noEncontrado());
		}
		// Se pide uno de más para saber si hay otra página sin contar toda la cuenta.
		return repositorio.listar(cuentaId, estado, desde, tamano + 1).collectList().map(filas -> {
			boolean hayMas = filas.size() > tamano;
			List<Cobro> cobros = hayMas ? filas.subList(0, tamano) : filas;
			Cobro ultimo = hayMas ? cobros.getLast() : null;
			return new Pagina(cobros, hayMas ? new Cursor(ultimo.fecha(), ultimo.id()) : null, reloj.instant());
		});
	}

	Mono<Resultado> detener(Cliente cliente, String cobroId, String motivoRecibido) {
		// La hora que cuenta es la de llegada, no la de escritura en la base de datos.
		Instant recibida = reloj.instant();
		String motivo = Motivo.validar(motivoRecibido);
		return repositorio.buscar(cobroId)
			.filter(cobro -> cliente.cuentas().contains(cobro.cuentaId()))
			.switchIfEmpty(Mono.error(ErrorNegocio::noEncontrado))
			.flatMap(cobro -> switch (cobro.estado()) {
				case DETENIDO -> existente(cobro);
				case PAGADO, RECHAZADO -> Mono.<Resultado>error(ErrorNegocio.cobroNoProgramado());
				case PROGRAMADO -> cobro.puedeDetenerse(recibida)
						? registrar(cobro, cliente, recibida, motivo)
						: Mono.<Resultado>error(ErrorNegocio.horaLimiteVencida());
			});
	}

	private Mono<Resultado> registrar(Cobro cobro, Cliente cliente, Instant recibida, String motivo) {
		return repositorio.registrarOrden(cobro, cliente.id(), recibida, motivo)
			.flatMap(orden -> resultado(orden, true, cobro))
			.switchIfEmpty(Mono.defer(() -> existente(cobro)));
	}

	private Mono<Resultado> existente(Cobro cobro) {
		return repositorio.ordenDeLaFactura(cobro)
			.switchIfEmpty(Mono.error(ErrorNegocio::cobroNoProgramado))
			.flatMap(orden -> resultado(orden, false, cobro));
	}

	private Mono<Resultado> resultado(OrdenNoPago orden, boolean creada, Cobro cobro) {
		return repositorio.pendientesDeLaFactura(cobro)
			.collectList()
			.map(cobros -> new Resultado(orden, creada, cobro, cobros));
	}
}
