package co.arrayan.cobros;

import java.nio.charset.StandardCharsets;
import java.util.List;

import co.arrayan.cobros.Propiedades.Cliente;
import reactor.core.publisher.Mono;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.authentication.ServerAuthenticationEntryPointFailureHandler;

/** Autenticación simulada: un token de prueba por cliente, sin sesión ni cookies. */
@Configuration
class Seguridad {

	private static final String PREFIJO = "Bearer ";

	@Bean
	SecurityWebFilterChain cadena(ServerHttpSecurity http, ReactiveAuthenticationManager autenticador) {
		ServerAuthenticationEntryPoint noAutenticado = (exchange, ex) -> {
			var respuesta = exchange.getResponse();
			respuesta.setStatusCode(HttpStatus.UNAUTHORIZED);
			respuesta.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
			byte[] cuerpo = """
					{"title":"No autenticado","status":401,"detail":"Inicia sesión para continuar.","codigo":"NO_AUTENTICADO"}"""
				.getBytes(StandardCharsets.UTF_8);
			return respuesta.writeWith(Mono.just(respuesta.bufferFactory().wrap(cuerpo)));
		};

		var filtro = new AuthenticationWebFilter(autenticador);
		filtro.setServerAuthenticationConverter(exchange -> Mono
			.justOrEmpty(exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION))
			.filter(valor -> valor.startsWith(PREFIJO))
			.map(valor -> new UsernamePasswordAuthenticationToken(null, valor.substring(PREFIJO.length()))));
		filtro.setAuthenticationFailureHandler(new ServerAuthenticationEntryPointFailureHandler(noAutenticado));

		return http
			// Sin cookies no hay credencial que el navegador envíe solo, así que no aplica CSRF.
			.csrf(ServerHttpSecurity.CsrfSpec::disable)
			.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
			.formLogin(ServerHttpSecurity.FormLoginSpec::disable)
			.logout(ServerHttpSecurity.LogoutSpec::disable)
			.authorizeExchange(rutas -> rutas.anyExchange().authenticated())
			.exceptionHandling(errores -> errores.authenticationEntryPoint(noAutenticado))
			.addFilterAt(filtro, SecurityWebFiltersOrder.AUTHENTICATION)
			.build();
	}

	@Bean
	ReactiveAuthenticationManager autenticador(Propiedades propiedades) {
		List<Cliente> clientes = propiedades.clientes();
		return solicitud -> Mono
			.justOrEmpty(clientes.stream().filter(c -> c.token().equals(solicitud.getCredentials())).findFirst())
			.<Authentication>map(c -> new UsernamePasswordAuthenticationToken(c, null, List.of()))
			.switchIfEmpty(Mono.error(() -> new BadCredentialsException("Token desconocido")));
	}
}
