package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/**
 * Navegador para las pruebas funcionales (perfil e2e). Selenium Manager resuelve
 * el chromedriver del Chrome instalado, así que no hay binarios en el repo.
 *
 * <p>Variables de entorno:</p>
 * <ul>
 *   <li>{@code E2E_API_URL}: el servicio levantado en local (por defecto http://localhost:8084).</li>
 *   <li>{@code E2E_WEB_URL}: vg-web-sigrc con ng serve (por defecto http://localhost:4200).</li>
 *   <li>{@code E2E_USERNAME} / {@code E2E_PASSWORD}: usuario de prueba con rol DOCTOR, ADMIN o
 *       MANAGER. Sin ellos, las pruebas que inician sesión se saltan.</li>
 *   <li>{@code E2E_HEADLESS=false}: muestra el navegador mientras corre.</li>
 * </ul>
 */
final class BrowserSupport {

    static final Duration WAIT = Duration.ofSeconds(20);

    private BrowserSupport() {
    }

    static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    static String apiUrl() {
        return env("E2E_API_URL", "http://localhost:8084");
    }

    static String webUrl() {
        return env("E2E_WEB_URL", "http://localhost:4200");
    }

    static WebDriver newChrome() {
        ChromeOptions options = new ChromeOptions();
        if (!"false".equalsIgnoreCase(env("E2E_HEADLESS", "true"))) {
            options.addArguments("--headless=new");
        }
        options.addArguments("--window-size=1440,900", "--lang=es-PE");
        return new ChromeDriver(options);
    }

    static WebDriverWait waitOn(WebDriver driver) {
        return new WebDriverWait(driver, WAIT);
    }
}
