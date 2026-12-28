package co.arrayan.cobros;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableConfigurationProperties(Propiedades.class)
public class CobrosApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(CobrosApiApplication.class, args);
	}

	@Bean
	Clock reloj(Propiedades propiedades) {
		Clock real = Clock.systemUTC();
		if (propiedades.fechaInicial() == null) {
			return real;
		}
		return Clock.offset(real, Duration.between(Instant.now(), propiedades.fechaInicial().toInstant()));
	}
}
