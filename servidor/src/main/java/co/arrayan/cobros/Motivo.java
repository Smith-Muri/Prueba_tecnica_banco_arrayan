package co.arrayan.cobros;

/** Regla del motivo. El cliente la repite en motivo.ts; si cambia aquí, cambia allá y en V1__esquema.sql. */
final class Motivo {

	static final int MINIMO = 10;

	static final int MAXIMO = 200;

	private Motivo() {
	}

	/** Cuenta caracteres (code points) y no unidades UTF-16, igual que PostgreSQL y el cliente. */
	static String validar(String texto) {
		String motivo = texto == null ? "" : texto.strip();
		int largo = motivo.codePointCount(0, motivo.length());
		// PostgreSQL no admite el carácter nulo en columnas de texto.
		if (largo < MINIMO || largo > MAXIMO || motivo.indexOf('\0') >= 0) {
			throw ErrorNegocio.motivoInvalido();
		}
		return motivo;
	}
}
