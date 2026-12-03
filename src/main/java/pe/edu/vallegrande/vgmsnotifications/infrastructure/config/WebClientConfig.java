package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.client.InMemoryReactiveOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.WebClientReactiveClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.reactive.function.client.ServerOAuth2AuthorizedClientExchangeFilterFunction;
import org.springframework.security.oauth2.client.AuthorizedClientServiceReactiveOAuth2AuthorizedClientManager;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * WebClient para el scheduler: no hay un usuario detrás, así que en vez de
 * propagar un JWT entrante (como hacen los adapters de otros servicios que
 * responden a una petición de usuario), este obtiene su propio token vía
 * client_credentials contra Keycloak (ver "notifications-poller" en
 * application.yaml) y lo adjunta automáticamente a cada llamada saliente.
 *
 * <p>Todas las llamadas salientes, incluida la que pide el token, tienen
 * límite de tiempo: conexión, respuesta, lectura y escritura. Una fuente que no
 * responde corta su revisión con error en vez de dejarla colgada.</p>
 */
@Configuration
public class WebClientConfig {

    static final int CONNECT_TIMEOUT_MS = 5_000;
    static final Duration RESPONSE_TIMEOUT = Duration.ofSeconds(10);
    static final int READ_WRITE_TIMEOUT_SECONDS = 15;

    /** Conector con los límites de tiempo, compartido por todos los WebClient del servicio. */
    static ReactorClientHttpConnector timeoutConnector() {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MS)
                .responseTimeout(RESPONSE_TIMEOUT)
                .doOnConnected(connection -> connection
                        .addHandlerLast(new ReadTimeoutHandler(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)));
        return new ReactorClientHttpConnector(httpClient);
    }

    /**
     * WebClient sin token automático, para las llamadas que llevan su propia
     * credencial: la petición del token de cada organización y las consultas a
     * las fuentes en nombre de una organización concreta. Si usaran el builder
     * de abajo, su filtro OAuth sobrescribiría la cabecera Authorization con el
     * token de servicio y volveríamos a consultar siempre la misma organización.
     */
    @Bean("plainWebClientBuilder")
    public WebClient.Builder plainWebClientBuilder() {
        return WebClient.builder().clientConnector(timeoutConnector());
    }

    @Bean
    @Primary
    public WebClient.Builder webClientBuilder(ReactiveClientRegistrationRepository clientRegistrations) {
        ReactiveOAuth2AuthorizedClientService clientService =
                new InMemoryReactiveOAuth2AuthorizedClientService(clientRegistrations);

        AuthorizedClientServiceReactiveOAuth2AuthorizedClientManager authorizedClientManager =
                new AuthorizedClientServiceReactiveOAuth2AuthorizedClientManager(clientRegistrations, clientService);
        WebClientReactiveClientCredentialsTokenResponseClient tokenClient =
                new WebClientReactiveClientCredentialsTokenResponseClient();
        tokenClient.setWebClient(WebClient.builder().clientConnector(timeoutConnector()).build());
        authorizedClientManager.setAuthorizedClientProvider(
                org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientProviderBuilder.builder()
                        .clientCredentials(cc -> cc.accessTokenResponseClient(tokenClient))
                        .build());

        ServerOAuth2AuthorizedClientExchangeFilterFunction oauth =
                new ServerOAuth2AuthorizedClientExchangeFilterFunction(authorizedClientManager);
        oauth.setDefaultClientRegistrationId("notifications-poller");

        return WebClient.builder().clientConnector(timeoutConnector()).filter(oauth);
    }
}
