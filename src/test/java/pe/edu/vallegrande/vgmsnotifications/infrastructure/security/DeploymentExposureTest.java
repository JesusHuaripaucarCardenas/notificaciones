package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-012: el despliegue no publica el servicio fuera de la red privada. Lee el
 * {@code docker-compose.yml} versionado y comprueba que el contenedor no mapea
 * puertos al host, que solo expone el puerto interno y que está únicamente en
 * {@code sigrc-network}, la red externa que comparte con el gateway (el único
 * servicio con puerto publicado). Si alguien agrega {@code ports}, la prueba falla.
 */
class DeploymentExposureTest {

    /** Nombre del proyecto en GitLab (vallegrande/as241s5_prs4/vg-ms-notifications). */
    private static final String SERVICE = "vg-ms-notifications";
    /** Nombre anterior, que el gateway todavía usa para enrutar. */
    private static final String LEGACY_ALIAS = "vg-ms-sigrc-notifications";
    private static final String NETWORK = "sigrc-network";

    @Test
    @SuppressWarnings("unchecked")
    void composeDoesNotPublishThePortOutsideThePrivateNetwork() throws IOException {
        Map<String, Object> compose = read();
        Map<String, Object> services = (Map<String, Object>) compose.get("services");
        assertThat(services).containsOnlyKeys(SERVICE);

        Map<String, Object> service = (Map<String, Object>) services.get(SERVICE);
        assertThat(service).doesNotContainKey("ports");
        assertThat(service).doesNotContainKey("network_mode");
        assertThat((List<Object>) service.get("expose")).extracting(String::valueOf).containsExactly("8084");
        Map<String, Object> serviceNetworks = (Map<String, Object>) service.get("networks");
        assertThat(serviceNetworks).containsOnlyKeys(NETWORK);
        assertThat((List<Object>) ((Map<String, Object>) serviceNetworks.get(NETWORK)).get("aliases"))
                .containsExactly(LEGACY_ALIAS);

        Map<String, Object> networks = (Map<String, Object>) compose.get("networks");
        assertThat(networks).containsOnlyKeys(NETWORK);
        assertThat((Map<String, Object>) networks.get(NETWORK)).containsEntry("external", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void containerRunsWithoutLinuxCapabilitiesOrPrivilegeEscalation() throws IOException {
        Map<String, Object> service = (Map<String, Object>) ((Map<String, Object>) read().get("services")).get(SERVICE);
        assertThat((List<Object>) service.get("cap_drop")).containsExactly("ALL");
        assertThat((List<Object>) service.get("security_opt")).contains("no-new-privileges:true");
        assertThat(service).doesNotContainKey("privileged");
    }

    @Test
    @SuppressWarnings("unchecked")
    void serviceAndContainerAreNamedAfterTheGitLabProject() throws IOException {
        Map<String, Object> service = (Map<String, Object>) ((Map<String, Object>) read().get("services")).get(SERVICE);
        assertThat(service).containsEntry("container_name", SERVICE);
    }

    @Test
    @SuppressWarnings("unchecked")
    void actuatorOnlyExposesHealthAndInfo() throws IOException {
        Map<String, Object> service = (Map<String, Object>) ((Map<String, Object>) read().get("services")).get(SERVICE);
        assertThat((List<Object>) service.get("environment"))
                .contains("MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,info");
    }

    private static Map<String, Object> read() throws IOException {
        try (InputStream in = Files.newInputStream(Path.of("docker-compose.yml"))) {
            return new Yaml().load(in);
        }
    }
}
