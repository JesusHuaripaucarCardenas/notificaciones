package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Asigna a cada petición un id de correlación: el que envía el gateway en
 * {@code X-Correlation-Id} si tiene un formato seguro, o uno nuevo. Lo deja en
 * el contexto reactivo para la auditoría y lo devuelve en la respuesta.
 *
 * <p>El valor recibido se valida antes de usarlo porque termina en los logs:
 * así nadie puede inyectar saltos de línea o texto arbitrario.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String received = exchange.getRequest().getHeaders().getFirst(Constants.HEADER_CORRELATION_ID);
        String correlationId = received != null && SAFE_ID.matcher(received).matches()
                ? received
                : UUID.randomUUID().toString();
        exchange.getResponse().getHeaders().set(Constants.HEADER_CORRELATION_ID, correlationId);
        return chain.filter(exchange)
                .contextWrite(context -> context.put(Constants.CORRELATION_ID_CONTEXT_KEY, correlationId));
    }
}
