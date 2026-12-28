package co.arrayan.cobros;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.JsonNode;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Import({ TestcontainersConfiguration.class, CobrosApiTest.RelojDePrueba.class })
@ExtendWith(OutputCaptureExtension.class)
class CobrosApiTest {

	static final String LAURA = "token-laura";

	static final String DIEGO = "token-diego";

	static final String ROSA = "token-rosa";

	static final String MOTIVO = "Ya no uso este servicio";

	static volatile Instant ahora;

	@TestConfiguration
	static class RelojDePrueba {

		@Bean
		@Primary
		Clock relojControlado() {
			return new Clock() {
				@Override
				public Instant instant() {
					return ahora;
				}

				@Override
				public ZoneId getZone() {
					return ZoneId.of("UTC");
				}

				@Override
				public Clock withZone(ZoneId zona) {
					return this;
				}
			};
		}
	}

	@Autowired
	WebTestClient web;

	@Autowired
	DatabaseClient bd;

	@BeforeEach
	void restaurar() {
		hora("2026-12-28T20:30:00-05:00");
		ejecutar("DELETE FROM orden_no_pago WHERE id <> 'N-1'");
		ejecutar("DELETE FROM cobro WHERE id LIKE 'T-%'");
	}

	// --- Consulta ---

	@Test
	void muestraDetenidoElCobroCuyaFacturaYaTeniaOrden() {
		var estados = estados(LAURA, "A-10");
		assertThat(estados).containsEntry("K-407", "DETENIDO")
			.containsEntry("K-408", "DETENIDO") // La versión actual lo mostraba PROGRAMADO.
			.containsEntry("K-409", "PROGRAMADO") // Misma empresa, otra factura.
			.containsEntry("K-401", "RECHAZADO")
			.containsEntry("K-411", "PAGADO")
			.hasSize(10);
	}

	@Test
	void indicaCualesPuedeDetenerYHastaCuando() {
		var cobros = consultar(LAURA, "/api/v1/cuentas/A-10/cobros").get("cobros");
		var detenibles = lista(cobros).stream().filter(c -> c.get("puedeDetenerse").asBoolean()).map(c -> c.get("cobroId").asString());
		assertThat(detenibles).containsExactly("K-403", "K-409", "K-406", "K-405", "K-402");
		var k402 = lista(cobros).stream().filter(c -> c.get("cobroId").asString().equals("K-402")).findFirst().orElseThrow();
		assertThat(Instant.parse(k402.get("horaLimite").asString())).isEqualTo(Instant.parse("2027-01-04T01:00:00Z"));
	}

	@Test
	void recorreTodasLasPaginasSinRepetirNiSaltar() {
		List<String> vistos = new ArrayList<>();
		String cursor = "";
		do {
			var pagina = consultar(LAURA, "/api/v1/cuentas/A-10/cobros?tamano=3" + cursor);
			lista(pagina.get("cobros")).forEach(c -> vistos.add(c.get("cobroId").asString()));
			var siguiente = pagina.get("siguienteCursor");
			cursor = siguiente == null || siguiente.isNull() ? null : "&cursor=" + siguiente.asString();
		}
		while (cursor != null);
		assertThat(vistos).containsExactly("K-403", "K-409", "K-406", "K-405", "K-402", "K-408", "K-404", "K-411", "K-401", "K-407");
	}

	@Test
	void filtraPorElEstadoQueVeElCliente() {
		var detenidos = consultar(LAURA, "/api/v1/cuentas/A-10/cobros?estado=DETENIDO").get("cobros");
		assertThat(lista(detenidos)).extracting(c -> c.get("cobroId").asString()).containsExactly("K-408", "K-407");
	}

	@ParameterizedTest
	@ValueSource(strings = { "tamano=0", "tamano=101", "tamano=x", "estado=OTRO", "cursor=basura", "cursor=%20" })
	void rechazaParametrosInvalidos(String parametros) {
		web.get().uri("/api/v1/cuentas/A-10/cobros?" + parametros).headers(h -> h.setBearerAuth(LAURA)).exchange()
			.expectStatus().isBadRequest().expectBody().jsonPath("$.codigo").isEqualTo("SOLICITUD_INVALIDA");
	}

	// --- Acceso y datos personales ---

	@Test
	void exigeAutenticacion() {
		web.get().uri("/api/v1/cuentas/A-10/cobros").exchange().expectStatus().isUnauthorized();
		web.get().uri("/api/v1/cuentas/A-10/cobros").headers(h -> h.setBearerAuth("otro")).exchange()
			.expectStatus().isUnauthorized().expectBody().jsonPath("$.codigo").isEqualTo("NO_AUTENTICADO");
	}

	@Test
	void noDistingueLoAjenoDeLoInexistente() {
		web.get().uri("/api/v1/cuentas/A-10/cobros").headers(h -> h.setBearerAuth(ROSA)).exchange().expectStatus().isNotFound();
		var ajeno = detener(ROSA, "K-402", MOTIVO);
		var inexistente = detener(ROSA, "K-999", MOTIVO);
		assertThat(ajeno.getStatus().value()).isEqualTo(404);
		assertThat(inexistente.getStatus().value()).isEqualTo(404);
		assertThat(ajeno.getResponseBody().get("detail")).isEqualTo(inexistente.getResponseBody().get("detail"));
		assertThat(ordenes()).isEqualTo(1);
	}

	@Test
	void soloSalenLosCuatroUltimosDigitosDeLaCuenta() {
		var pagina = consultar(LAURA, "/api/v1/cuentas/A-10/cobros");
		assertThat(pagina.get("cuentaTerminaEn").asString()).isEqualTo("7715");
		assertThat(pagina.toString()).doesNotContain("240018837715");
	}

	@Test
	void elMotivoNoApareceEnRespuestasNiRegistros(CapturedOutput salida) {
		String secreto = "MOTIVO-SECRETO-123";
		assertThat(detener(LAURA, "K-402", secreto).getResponseBody().toString()).doesNotContain(secreto);
		assertThat(detener(LAURA, "K-404", secreto).getResponseBody().toString()).doesNotContain(secreto);
		assertThat(detener(LAURA, "K-406", secreto.repeat(20)).getResponseBody().toString()).doesNotContain(secreto);
		web.post().uri("/api/v1/cobros/K-406/ordenes-no-pago").headers(h -> h.setBearerAuth(LAURA))
			.header("Content-Type", "application/json").bodyValue("{\"motivo\": \"" + secreto).exchange()
			.expectStatus().isBadRequest().expectBody(String.class).value(cuerpo -> assertThat(cuerpo).doesNotContain(secreto));
		assertThat(salida.getAll()).doesNotContain(secreto).doesNotContain("240018837715");
	}

	// --- Órdenes de no pago ---

	@Test
	void detieneTodosLosCobrosDeLaFacturaYNadaMas() {
		var respuesta = detener(LAURA, "K-402", MOTIVO);
		assertThat(respuesta.getStatus().value()).isEqualTo(201);
		assertThat(ids(respuesta, "detenidos")).containsExactly("K-402", "K-403");
		assertThat(estados(LAURA, "A-10")).containsEntry("K-402", "DETENIDO")
			.containsEntry("K-403", "DETENIDO")
			.containsEntry("K-406", "PROGRAMADO") // Mismo número de factura, otra empresa.
			.containsEntry("K-401", "RECHAZADO");
	}

	@Test
	void detieneTambienLosCobrosQueLaEmpresaPresenteDespues() {
		detener(LAURA, "K-402", MOTIVO);
		ejecutar("""
				INSERT INTO cobro VALUES ('T-1', 'A-10', 'E-1', 'Energía del Norte', '55120', '2027-01-20', 199000, 'PROGRAMADO', 'C-1')""");
		assertThat(estados(LAURA, "A-10")).containsEntry("T-1", "DETENIDO");
	}

	@Test
	void avisaDelCobroDeLaMismaFacturaQueYaNoSePuedeDetener() {
		var respuesta = detener(DIEGO, "K-405", MOTIVO);
		assertThat(respuesta.getStatus().value()).isEqualTo(201);
		assertThat(ids(respuesta, "detenidos")).containsExactly("K-405");
		assertThat(ids(respuesta, "noDetenidos")).containsExactly("K-404");
		assertThat(estados(DIEGO, "A-10")).containsEntry("K-404", "PROGRAMADO").containsEntry("K-405", "DETENIDO");
	}

	@Test
	void aceptaJustoEnLaHoraLimiteYRechazaDespues() {
		hora("2027-01-03T20:00:00.001-05:00");
		rechaza("K-402", "HORA_LIMITE_VENCIDA");
		assertThat(ordenes()).isEqualTo(1);
		hora("2027-01-03T20:00:00-05:00");
		assertThat(detener(LAURA, "K-402", MOTIVO).getStatus().value()).isEqualTo(201);
	}

	@Test
	void rechazaCobrosQueYaNoEstanProgramados() {
		rechaza("K-401", "COBRO_NO_PROGRAMADO");
		rechaza("K-411", "COBRO_NO_PROGRAMADO");
	}

	@Test
	void repetirLaOrdenDevuelveLaMisma() {
		var primera = detener(LAURA, "K-402", MOTIVO).getResponseBody();
		var segunda = detener(LAURA, "K-403", "Otro motivo distinto");
		assertThat(segunda.getStatus().value()).isEqualTo(200);
		assertThat(segunda.getResponseBody().get("ordenId")).isEqualTo(primera.get("ordenId"));
		assertThat(segunda.getResponseBody().get("yaExistia").asBoolean()).isTrue();
		assertThat(segunda.getResponseBody().get("registradaPorOtroTitular").asBoolean()).isFalse();
	}

	@Test
	void dosTitularesALaVezDejanUnaSolaOrden() {
		// Cobros distintos de la misma factura, 20 solicitudes simultáneas.
		var respuestas = Flux.range(0, 20)
			.flatMap(i -> reactor.core.publisher.Mono
				.fromCallable(() -> i % 2 == 0 ? detener(LAURA, "K-402", MOTIVO) : detener(DIEGO, "K-403", MOTIVO))
				.subscribeOn(Schedulers.boundedElastic()), 20)
			.collectList()
			.block();
		assertThat(respuestas).filteredOn(r -> r.getStatus().value() == 201).hasSize(1);
		assertThat(respuestas).filteredOn(r -> r.getStatus().value() == 200).hasSize(19);
		assertThat(respuestas.stream().map(r -> r.getResponseBody().get("ordenId").asString()).distinct()).hasSize(1);
		assertThat(respuestas).filteredOn(r -> r.getResponseBody().get("registradaPorOtroTitular").asBoolean()).hasSize(10);
		assertThat(ordenes()).isEqualTo(2);
	}

	@Test
	void validaElLargoDelMotivoEnCaracteres() {
		for (String invalido : new String[] { null, "", "corto", "   123456789   ", "x".repeat(201), "🙂".repeat(9), "nulo\0en medio" }) {
			var respuesta = detener(LAURA, "K-402", invalido);
			assertThat(respuesta.getStatus().value()).isEqualTo(400);
			assertThat(respuesta.getResponseBody().get("codigo").asString()).isEqualTo("MOTIVO_INVALIDO");
		}
		assertThat(detener(LAURA, "K-402", "1234567890").getStatus().value()).isEqualTo(201);
		assertThat(detener(LAURA, "K-406", "🙂".repeat(200)).getStatus().value()).isEqualTo(201);
	}

	// --- Apoyo ---

	private static void hora(String texto) {
		ahora = OffsetDateTime.parse(texto).toInstant();
	}

	private void ejecutar(String sql) {
		bd.sql(sql).fetch().rowsUpdated().block();
	}

	private long ordenes() {
		return bd.sql("SELECT count(*) FROM orden_no_pago").mapValue(Long.class).one().block();
	}

	private JsonNode consultar(String token, String uri) {
		return web.get().uri(uri).headers(h -> h.setBearerAuth(token)).exchange().expectStatus().isOk()
			.expectBody(JsonNode.class).returnResult().getResponseBody();
	}

	private Map<String, String> estados(String token, String cuenta) {
		return lista(consultar(token, "/api/v1/cuentas/" + cuenta + "/cobros").get("cobros")).stream()
			.collect(Collectors.toMap(c -> c.get("cobroId").asString(), c -> c.get("estado").asString()));
	}

	private EntityExchangeResult<JsonNode> detener(String token, String cobroId, String motivo) {
		return web.post().uri("/api/v1/cobros/{id}/ordenes-no-pago", cobroId).headers(h -> h.setBearerAuth(token))
			.bodyValue(java.util.Collections.singletonMap("motivo", motivo)).exchange()
			.expectBody(JsonNode.class).returnResult();
	}

	private void rechaza(String cobroId, String codigo) {
		var respuesta = detener(LAURA, cobroId, MOTIVO);
		assertThat(respuesta.getStatus().value()).isEqualTo(409);
		assertThat(respuesta.getResponseBody().get("codigo").asString()).isEqualTo(codigo);
	}

	private static List<String> ids(EntityExchangeResult<JsonNode> respuesta, String campo) {
		return lista(respuesta.getResponseBody().get(campo)).stream().map(c -> c.get("cobroId").asString()).toList();
	}

	private static List<JsonNode> lista(JsonNode arreglo) {
		List<JsonNode> nodos = new ArrayList<>();
		arreglo.forEach(nodos::add);
		return nodos;
	}
}
