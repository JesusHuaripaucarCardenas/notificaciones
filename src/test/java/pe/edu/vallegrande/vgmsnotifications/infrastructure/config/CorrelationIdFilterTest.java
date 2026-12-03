package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    private String run(MockServerWebExchange exchange) {
        AtomicReference<String> seen = new AtomicReference<>();
        WebFilterChain chain = ignored -> Mono.deferContextual(context -> {
            seen.set(context.get(Constants.CORRELATION_ID_CONTEXT_KEY));
            return Mono.empty();
        });
        filter.filter(exchange, chain).block();
        return seen.get();
    }

    @Test
    @DisplayName("respeta el id de correlación válido que envía el gateway")
    void keepsSafeIncomingId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x")
                .header(Constants.HEADER_CORRELATION_ID, "abc-12345-def"));

        assertThat(run(exchange)).isEqualTo("abc-12345-def");
        assertThat(exchange.getResponse().getHeaders().getFirst(Constants.HEADER_CORRELATION_ID))
                .isEqualTo("abc-12345-def");
    }

    @Test
    @DisplayName("descarta un id con caracteres que podrían inyectar texto en los logs")
    void replacesUnsafeIncomingId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x")
                .header(Constants.HEADER_CORRELATION_ID, "abc\nAUDIT action=FAKE"));

        assertThat(run(exchange)).doesNotContain("\n").hasSize(36);
    }

    @Test
    @DisplayName("sin header, genera uno nuevo")
    void generatesWhenMissing() {
        assertThat(run(MockServerWebExchange.from(MockServerHttpRequest.get("/x")))).hasSize(36);
    }
}
