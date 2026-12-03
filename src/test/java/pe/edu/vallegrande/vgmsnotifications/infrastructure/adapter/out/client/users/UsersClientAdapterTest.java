package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.UserAccountSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users.mapper.UserAccountClientMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UsersClientAdapterTest {

    private final UserAccountClientMapper mapper = new UserAccountClientMapper(new ObjectMapper());
    private final List<ClientRequest> requests = new ArrayList<>();

    private UsersClientAdapter adapter(HttpStatus status, String body) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            requests.add(request);
            return Mono.just(ClientResponse.create(status)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(body).build());
        });
        return new UsersClientAdapter(builder, "http://gateway/api/v1/users", mapper);
    }

    @Test
    @DisplayName("consulta vg-ms-users con el token y la organización de quien llama")
    void fetchesAccountsWithCallerScope() {
        UsersClientAdapter adapter = adapter(HttpStatus.OK, """
                {"data":[{"username":"aquispe","email":"ana@correo.com","organizationId":"org-1"},
                         {"username":"","email":"sin-usuario@correo.com"}]}
                """);

        StepVerifier.create(adapter.fetchAccounts("org-1").contextWrite(CallerToken.of("token-123")))
                .expectNext(new UserAccountSnapshot("aquispe", "ana@correo.com", "org-1"))
                .verifyComplete();

        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer token-123");
        assertThat(requests.get(0).headers().getFirst("X-Organization-Id")).isEqualTo("org-1");
    }

    @Test
    @DisplayName("sin token en el contexto no consulta nada")
    void withoutTokenNothingIsFetched() {
        StepVerifier.create(adapter(HttpStatus.OK, "[]").fetchAccounts("org-1")).verifyComplete();
        assertThat(requests).isEmpty();
    }

    @Test
    @DisplayName("una falla de vg-ms-users llega como falla externa")
    void upstreamFailureIsExternal() {
        StepVerifier.create(adapter(HttpStatus.BAD_GATEWAY, "{}").fetchAccounts(null)
                        .contextWrite(CallerToken.of("token-123")))
                .expectError(ExternalServiceException.class)
                .verify();
    }

    @Test
    @DisplayName("el mapper entiende la lista plana y la paginada, y descarta lo que no es lista")
    void mapperShapes() throws Exception {
        ObjectMapper json = new ObjectMapper();
        assertThat(mapper.toSnapshots(json.readTree("""
                [{"username":"u1","email":"u1@c.com"}]
                """), null)).containsExactly(new UserAccountSnapshot("u1", "u1@c.com", null));
        assertThat(mapper.toSnapshots(json.readTree("""
                {"data":{"content":[{"username":"u2","email":"u2@c.com","organizationId":" "}]}}
                """), null)).containsExactly(new UserAccountSnapshot("u2", "u2@c.com", null));
        assertThat(mapper.toSnapshots(json.readTree("{\"data\":{}}"), "org-1")).isEmpty();
        assertThat(mapper.toSnapshots(null, "org-1")).isEmpty();
    }

    @Test
    @DisplayName("sin organización en la cuenta se usa la de la consulta; la que informa vg-ms-users manda")
    void mapperScopesAccountsToTheQueriedOrganization() throws Exception {
        ObjectMapper json = new ObjectMapper();
        assertThat(mapper.toSnapshots(json.readTree("""
                [{"username":"u1","email":"u1@c.com"},
                 {"username":"u2","email":"u2@c.com","organizationId":"org-2"}]
                """), "org-1")).containsExactly(
                new UserAccountSnapshot("u1", "u1@c.com", "org-1"),
                new UserAccountSnapshot("u2", "u2@c.com", "org-2"));
    }
}
