package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import reactor.core.publisher.Mono;
import reactor.util.context.Context;

/**
 * Lleva el token de quien hace la petición a través de la cadena reactiva, para
 * que las fuentes se consulten con su identidad y no con una cuenta de servicio.
 *
 * <p><b>Por qué existe.</b> Las fuentes acotan lo que devuelven al
 * {@code organizationId} del token de quien llama. Un usuario ya tiene ese
 * claim —es lo que le permite ver lo suyo en toda la plataforma— así que
 * aprovechar su token evita tener que crear una identidad por organización solo
 * para el barrido.</p>
 *
 * <p>Viaja por el contexto de Reactor en vez de por la firma de los puertos: el
 * dominio no tiene por qué saber qué es un token, y los adaptadores de las
 * fuentes no cambian.</p>
 */
public final class CallerToken {

    private static final String CONTEXT_KEY = "notifications.callerToken";

    private CallerToken() {
    }

    /** Contexto que hace que las consultas posteriores usen este token. */
    public static Context of(String token) {
        return token == null || token.isBlank() ? Context.empty() : Context.of(CONTEXT_KEY, token);
    }

    /**
     * Token de quien llama, o vacío si la cadena no se originó en una petición
     * (por ejemplo, el barrido programado).
     */
    public static Mono<String> current() {
        return Mono.deferContextual(ctx -> ctx.hasKey(CONTEXT_KEY)
                ? Mono.just(ctx.get(CONTEXT_KEY))
                : Mono.empty());
    }
}
