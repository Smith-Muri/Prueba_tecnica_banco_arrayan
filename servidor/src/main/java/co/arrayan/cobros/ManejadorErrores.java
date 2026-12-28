package co.arrayan.cobros;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

@RestControllerAdvice
class ManejadorErrores {

	private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

	@ExceptionHandler
	ResponseEntity<ProblemDetail> negocio(ErrorNegocio ex) {
		return problema(ex.status, ex.codigo, ex.getMessage());
	}

	/** Cuerpo ilegible, parámetro mal formado o ruta inexistente. No repite lo que envió el cliente. */
	@ExceptionHandler
	ResponseEntity<ProblemDetail> solicitud(ResponseStatusException ex) {
		return problema(HttpStatus.valueOf(ex.getStatusCode().value()), "SOLICITUD_INVALIDA", "La solicitud no es válida.");
	}

	/** Registra el tipo y el origen, no el mensaje: los errores de la base de datos pueden citar el motivo. */
	@ExceptionHandler
	ResponseEntity<ProblemDetail> inesperado(Exception ex, ServerWebExchange exchange) {
		StackTraceElement[] pila = ex.getStackTrace();
		log.error("Error inesperado peticion={} tipo={} origen={}", exchange.getRequest().getId(), ex.getClass().getName(),
				pila.length > 0 ? pila[0] : "desconocido");
		return problema(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "No pudimos completar la operación. Inténtalo de nuevo.");
	}

	private static ResponseEntity<ProblemDetail> problema(HttpStatus status, String codigo, String mensaje) {
		ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(status, mensaje);
		cuerpo.setProperty("codigo", codigo);
		return ResponseEntity.status(status).body(cuerpo);
	}
}
