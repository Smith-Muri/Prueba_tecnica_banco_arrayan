package co.arrayan.cobros;

import org.springframework.http.HttpStatus;

/** Error previsto, con un código estable para el cliente. El mensaje nunca lleva datos personales. */
class ErrorNegocio extends RuntimeException {

	final HttpStatus status;

	final String codigo;

	private ErrorNegocio(HttpStatus status, String codigo, String mensaje) {
		super(mensaje);
		this.status = status;
		this.codigo = codigo;
	}

	/** Misma respuesta si no existe o si es de otra cuenta, para no revelar qué identificadores existen. */
	static ErrorNegocio noEncontrado() {
		return new ErrorNegocio(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "No encontramos lo que buscas en tus cuentas.");
	}

	static ErrorNegocio solicitudInvalida(String mensaje) {
		return new ErrorNegocio(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", mensaje);
	}

	static ErrorNegocio motivoInvalido() {
		return new ErrorNegocio(HttpStatus.BAD_REQUEST, "MOTIVO_INVALIDO", "El motivo debe tener entre 10 y 200 caracteres.");
	}

	static ErrorNegocio horaLimiteVencida() {
		return new ErrorNegocio(HttpStatus.CONFLICT, "HORA_LIMITE_VENCIDA",
				"La hora límite para detener este cobro ya pasó. No registramos la orden.");
	}

	static ErrorNegocio cobroNoProgramado() {
		return new ErrorNegocio(HttpStatus.CONFLICT, "COBRO_NO_PROGRAMADO",
				"Este cobro ya no está programado, así que no se puede detener.");
	}
}
