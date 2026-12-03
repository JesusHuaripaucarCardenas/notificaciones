package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas funcionales del microservicio en el navegador, sin credenciales: se
 * recorre su Swagger UI como lo haría una persona y se ejecuta una operación
 * real contra el servicio levantado en local.
 *
 * <p>Requisito: el servicio corriendo con el perfil dev
 * ({@code SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run}).</p>
 */
@Tag("e2e")
@DisplayName("Selenium · Swagger UI de vg-ms-notifications")
class SwaggerUiSeleniumTest {

    private static final String INBOX_PATH = "/api/v1/notifications/mine";

    private static WebDriver driver;

    @BeforeAll
    static void openBrowser() {
        driver = BrowserSupport.newChrome();
    }

    @AfterAll
    static void closeBrowser() {
        if (driver != null) {
            driver.quit();
        }
    }

    @BeforeEach
    void openSwaggerUi() {
        driver.get(BrowserSupport.apiUrl() + "/swagger-ui.html");
        BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".info .title")));
    }

    @Test
    @DisplayName("la documentación carga con el nombre y la versión del servicio")
    void showsTheServiceTitle() {
        String title = driver.findElement(By.cssSelector(".info .title")).getText();

        assertThat(title).contains("vg-ms-notifications API").contains("v1");
    }

    @Test
    @DisplayName("lista la bandeja del usuario y las operaciones de administración")
    void listsTheNotificationOperations() {
        WebElement inbox = operation("get", INBOX_PATH);

        assertThat(inbox.getText()).contains("Listar las notificaciones de los roles de quien llama");
        assertThat(driver.findElements(By.cssSelector(".opblock-tag"))).extracting(WebElement::getText)
                .anyMatch(tag -> tag.contains("Administración de notificaciones"));
    }

    @Test
    @DisplayName("consultar la bandeja sin token desde Swagger UI devuelve 401")
    void executingWithoutTokenIsRejected() {
        WebElement inbox = operation("get", INBOX_PATH);
        inbox.findElement(By.cssSelector(".opblock-summary")).click();

        inside(inbox, ".try-out__btn").click();
        inside(inbox, ".execute").click();

        WebElement status = inside(inbox, ".live-responses-table tr.response .response-col_status");
        assertThat(status.getText()).startsWith("401");
    }

    @Test
    @DisplayName("el health del servicio responde UP en el navegador")
    void healthIsUp() {
        driver.get(BrowserSupport.apiUrl() + "/actuator/health");

        assertThat(driver.findElement(By.tagName("body")).getText()).contains("\"status\":\"UP\"");
    }

    /** Bloque de Swagger UI de una operación, por método HTTP y ruta exacta. */
    private static WebElement operation(String method, String path) {
        By block = By.xpath("//div[contains(@class,'opblock-" + method + "')]"
                + "[.//*[contains(@class,'opblock-summary-path') and @data-path='" + path + "']]");
        return BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfElementLocated(block));
    }

    /** Espera a que aparezca y sea visible un elemento dentro del bloque (Swagger UI lo pinta al expandir). */
    private static WebElement inside(WebElement parent, String css) {
        return BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfNestedElementsLocatedBy(
                parent, By.cssSelector(css))).get(0);
    }
}
