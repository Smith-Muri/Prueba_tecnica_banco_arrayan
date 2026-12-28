package co.arrayan.cobros;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("arrayan")
public record Propiedades(OffsetDateTime fechaInicial, List<Cliente> clientes, List<Cuenta> cuentas) {

	public record Cliente(String id, String nombre, String token, List<String> cuentas) {

		@Override
		public String toString() {
			return "Cliente[" + id + "]";
		}
	}

	public record Cuenta(String id, String numero) {

		String ultimosDigitos() {
			return numero.substring(numero.length() - 4);
		}

		@Override
		public String toString() {
			return "Cuenta[" + id + "]";
		}
	}

	String ultimosDigitos(String cuentaId) {
		return cuentas.stream().filter(c -> c.id().equals(cuentaId)).findFirst().orElseThrow().ultimosDigitos();
	}
}
