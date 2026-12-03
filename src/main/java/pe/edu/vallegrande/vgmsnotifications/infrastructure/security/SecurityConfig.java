package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoders;
import org.springframework.security.oauth2.jwt.SupplierReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Autorización por operación con menor privilegio (SEC-007) y denegación por
 * defecto (SEC-025).
 *
 * <ul>
 *   <li>Lectura de la bandeja, marcado como leída y reporte de actividad:
 *       solo {@link #READER_ROLES}.</li>
 *   <li>Alta manual y desactivación (mutaciones administrativas): solo
 *       {@link #MANAGEMENT_ROLES}.</li>
 *   <li>Correo de bienvenida: solo {@link #WELCOME_ROLES}.</li>
 *   <li>Cualquier otra ruta o método: {@code denyAll()}. No existe ninguna regla
 *       {@code authenticated()}; un token válido sin el rol de la operación
 *       recibe 403.</li>
 * </ul>
 *
 * <p>Validación del JWT ({@link #jwtDecoder}): firma (JWKS del issuer), issuer,
 * vencimiento y audiencia (SEC-004-D). La audiencia del contrato son los
 * clientes de {@code security.jwt.allowed-clients}: el token debe traer alguno
 * en {@code aud} o haber sido emitido para él ({@code azp}); ver
 * {@link JwtAudienceValidator}. El token de la cuenta de servicio
 * {@code vg-ms-notifications} es saliente (lo validan Keycloak y
 * ms-appointments) y aquí se rechaza: no es de un cliente permitido.</p>
 *
 * <p>Los controllers repiten la misma política con {@code @PreAuthorize}.
 * Públicos solo el health y el info del actuator (healthcheck del contenedor).
 * La documentación OpenAPI se abre únicamente si springdoc está activo; en
 * producción está apagado y esas rutas caen en {@code denyAll()}.</p>
 */
@Configuration
@EnableWebFluxSecurity
@EnableReactiveMethodSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_MATCHERS = {
        "/actuator/health",
        "/actuator/health/**",
        "/actuator/info"
    };
    /**
     * Documentación OpenAPI. Solo se abre si springdoc está activo (dev y el
     * pipeline); en prod springdoc está apagado y estas rutas caen en la
     * denegación por defecto.
     */
    private static final String[] API_DOCS_MATCHERS = {
        "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/webjars/swagger-ui/**"
    };


    private static final String NOTIFICATIONS = Constants.API_NOTIFICATIONS;

    /** Roles del realm que usan la bandeja (lectura, marcado y actividad). */
    static final String[] READER_ROLES = {
        Constants.ROLE_SUPER_ADMIN, Constants.ROLE_ADMIN, Constants.ROLE_MANAGER, Constants.ROLE_DOCTOR,
        Constants.ROLE_CASHIER, Constants.ROLE_BUYER, Constants.ROLE_ACCOUNTANT, Constants.ROLE_USER
    };

    /** Creación manual y desactivación: administración de la sede. */
    static final String[] MANAGEMENT_ROLES = {Constants.ROLE_ADMIN, Constants.ROLE_MANAGER};

    /** Correo de bienvenida: los perfiles que pueden dar de alta usuarios. */
    static final String[] WELCOME_ROLES = {Constants.ROLE_ADMIN, Constants.ROLE_MANAGER, Constants.ROLE_SUPER_ADMIN};

    /**
     * Decoder del resource server con la validación completa del token. Se arma
     * de forma perezosa (en la primera petición), igual que el de Spring Boot,
     * para que el arranque no dependa de que Keycloak responda.
     */
    @Bean
    public ReactiveJwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
            @Value("${security.jwt.allowed-clients}") List<String> allowedClients) {
        OAuth2TokenValidator<Jwt> validator = tokenValidator(issuerUri, allowedClients);
        return new SupplierReactiveJwtDecoder(() -> {
            NimbusReactiveJwtDecoder decoder = (NimbusReactiveJwtDecoder) ReactiveJwtDecoders.fromIssuerLocation(issuerUri);
            decoder.setJwtValidator(validator);
            return decoder;
        });
    }

    /** Vencimiento, issuer y audiencia: lo que debe cumplir todo token entrante. */
    public static OAuth2TokenValidator<Jwt> tokenValidator(String issuerUri, List<String> allowedClients) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuerUri),
                new JwtAudienceValidator(allowedClients));
    }

    @Bean
    public SecurityWebFilterChain securityFilterChain(
            ServerHttpSecurity http,
            @Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled) {
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(exchange -> {
                exchange.pathMatchers(PUBLIC_MATCHERS).permitAll();
                if (apiDocsEnabled) {
                    exchange.pathMatchers(API_DOCS_MATCHERS).permitAll();
                }
                exchange
                    // Lectura
                    .pathMatchers(HttpMethod.GET, NOTIFICATIONS + "/mine", NOTIFICATIONS + "/mine/unread-count",
                            NOTIFICATIONS + "/*").hasAnyRole(READER_ROLES)
                    // Mutaciones del propio lector
                    .pathMatchers(HttpMethod.PATCH, NOTIFICATIONS + "/*/read").hasAnyRole(READER_ROLES) // incluye /mine/read
                    .pathMatchers(HttpMethod.POST, NOTIFICATIONS + "/activities").hasAnyRole(READER_ROLES)
                    // Mutaciones administrativas
                    .pathMatchers(HttpMethod.POST, NOTIFICATIONS).hasAnyRole(MANAGEMENT_ROLES)
                    .pathMatchers(HttpMethod.PATCH, NOTIFICATIONS + "/*/status").hasAnyRole(MANAGEMENT_ROLES)
                    .pathMatchers(HttpMethod.POST, NOTIFICATIONS + "/welcome").hasAnyRole(WELCOME_ROLES)
                    // Denegación por defecto: lo que no está arriba se rechaza
                    .anyExchange().denyAll();
            })
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
            )
            .build();
    }

    @Bean
    public Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(this::extractRealmRoles);
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }

    @SuppressWarnings("unchecked")
    private Collection<GrantedAuthority> extractRealmRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaim("realm_access");
        if (realmAccess == null || realmAccess.get("roles") == null) {
            return List.of();
        }
        Collection<String> roles = (Collection<String>) realmAccess.get("roles");
        return roles.stream()
            .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()))
            .toList();
    }
}
