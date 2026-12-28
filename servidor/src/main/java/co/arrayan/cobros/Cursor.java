package co.arrayan.cobros;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;

/** Posición del último cobro entregado. Viaja codificado para que el cliente no dependa de su forma. */
record Cursor(LocalDate fecha, String cobroId) {

	String codificar() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((fecha + "|" + cobroId).getBytes(StandardCharsets.UTF_8));
	}

	static Cursor decodificar(String texto) {
		try {
			String[] partes = new String(Base64.getUrlDecoder().decode(texto), StandardCharsets.UTF_8).split("\\|", 2);
			if (partes[1].indexOf('\0') >= 0) {
				throw new IllegalArgumentException();
			}
			return new Cursor(LocalDate.parse(partes[0]), partes[1]);
		}
		catch (RuntimeException ex) {
			throw ErrorNegocio.solicitudInvalida("El cursor no es válido. Vuelve a la primera página.");
		}
	}
}
