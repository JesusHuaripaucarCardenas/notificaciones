package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * Página que se pide a los listados de citas, terapias y consultas, definida
 * en un solo lugar para las tres fuentes (CODE6-02).
 */
public final class SourcePage {

    /** Primera página del listado, con el tamaño que cubre la ventana de novedad. */
    public static final int FIRST_PAGE = 0;
    public static final int PAGE_SIZE = 200;

    private SourcePage() {
    }

    /** La URL del listado con la primera página, armada sin concatenar texto (SEC-016). */
    public static URI firstPageOf(String listUrl) {
        return UriComponentsBuilder.fromUriString(listUrl)
                .queryParam("page", FIRST_PAGE)
                .queryParam("size", PAGE_SIZE)
                .encode()
                .build()
                .toUri();
    }
}
