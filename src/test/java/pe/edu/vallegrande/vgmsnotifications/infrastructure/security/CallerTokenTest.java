package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CallerTokenTest {

    @Test
    @DisplayName("el token de quien llama viaja por la cadena reactiva")
    void tokenTravelsThroughTheChain() {
        StepVerifier.create(CallerToken.current().contextWrite(CallerToken.of("token-de-lucia")))
                .expectNext("token-de-lucia")
                .verifyComplete();
    }

    @Test
    @DisplayName("sin peticionario no hay token: es el caso del barrido programado")
    void withoutCallerThereIsNoToken() {
        StepVerifier.create(CallerToken.current()).verifyComplete();
    }

    @Test
    @DisplayName("un token vacío no contamina el contexto")
    void blankTokenIsIgnored() {
        StepVerifier.create(CallerToken.current().contextWrite(CallerToken.of("  "))).verifyComplete();
        StepVerifier.create(CallerToken.current().contextWrite(CallerToken.of(null))).verifyComplete();
    }

    @Test
    @DisplayName("el repliegue a la cuenta de servicio solo actúa cuando no hay peticionario")
    void fallbackOnlyWithoutCaller() {
        Mono<String> withFallback = CallerToken.current().switchIfEmpty(Mono.just("cuenta-de-servicio"));

        StepVerifier.create(withFallback.contextWrite(CallerToken.of("token-de-lucia")))
                .expectNext("token-de-lucia")
                .verifyComplete();

        StepVerifier.create(withFallback)
                .expectNext("cuenta-de-servicio")
                .verifyComplete();
    }
}
