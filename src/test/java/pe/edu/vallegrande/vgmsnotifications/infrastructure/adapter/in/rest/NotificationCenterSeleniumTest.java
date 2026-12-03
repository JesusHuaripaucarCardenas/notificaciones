package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Flujo funcional del centro de notificaciones en vg-web-sigrc: la ruta
 * protegida, el inicio de sesión por Keycloak, la campana con las notificaciones
 * recientes y el historial con los reportes.
 *
 * <p>Requisitos: el front con {@code ng serve} y el servicio en local. Las
 * pruebas con sesión necesitan {@code E2E_USERNAME} y {@code E2E_PASSWORD} de
 * un usuario de prueba; sin ellas se saltan. Las credenciales nunca se escriben
 * en el repo.</p>
 */
@Tag("e2e")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Selenium · Centro de notificaciones en vg-web-sigrc")
class NotificationCenterSeleniumTest {

    private static final String HOME_PATH = "/dashboard";
    private static final By BELL = By.cssSelector(".notification-center__trigger");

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

    @Test
    @Order(1)
    @DisplayName("sin sesión, el panel principal lleva a la pantalla de inicio de sesión")
    void dashboardRequiresSession() {
        driver.get(BrowserSupport.webUrl() + HOME_PATH);

        WebElement loginButton = BrowserSupport.waitOn(driver)
                .until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".login-form .btn-submit")));
        assertThat(driver.getCurrentUrl()).contains("/login");
        assertThat(loginButton.getText()).contains("Iniciar sesión");
    }

    @Test
    @Order(2)
    @DisplayName("con un usuario de prueba, inicia sesión por Keycloak y ve la campana")
    void signsInAndSeesTheBell() {
        String username = BrowserSupport.env("E2E_USERNAME", "");
        String password = BrowserSupport.env("E2E_PASSWORD", "");
        assumeTrue(!username.isEmpty() && !password.isEmpty(), "Sin E2E_USERNAME/E2E_PASSWORD: se omite el flujo con sesión");

        driver.get(BrowserSupport.webUrl() + "/login");
        BrowserSupport.waitOn(driver)
                .until(ExpectedConditions.elementToBeClickable(By.cssSelector(".login-form .btn-submit"))).click();

        // Formulario estándar de Keycloak
        BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfElementLocated(By.id("username")))
                .sendKeys(username);
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.id("kc-login")).click();

        BrowserSupport.waitOn(driver).until(ExpectedConditions.urlContains(BrowserSupport.webUrl()));
        driver.get(BrowserSupport.webUrl() + HOME_PATH);

        assertThat(BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfElementLocated(BELL)).isDisplayed())
                .isTrue();
    }

    @Test
    @Order(3)
    @DisplayName("la campana abre el panel de notificaciones recientes")
    void bellOpensRecentNotifications() {
        assumeTrue(isSignedIn(), "Requiere la sesión de la prueba anterior");

        driver.findElement(BELL).click();

        WebElement panel = BrowserSupport.waitOn(driver).until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector(".notification-center__panel")));
        assertThat(panel.getAttribute("aria-label")).isEqualTo("Notificaciones recientes");
    }

    @Test
    @Order(4)
    @DisplayName("Reportes abre el historial de notificaciones")
    void reportsOpensTheHistory() {
        assumeTrue(isSignedIn(), "Requiere la sesión de la prueba anterior");
        if (driver.findElements(By.cssSelector(".notification-center__panel")).isEmpty()) {
            driver.findElement(BELL).click();
        }

        BrowserSupport.waitOn(driver)
                .until(ExpectedConditions.elementToBeClickable(By.cssSelector(".notification-center__reports"))).click();

        WebElement title = BrowserSupport.waitOn(driver)
                .until(ExpectedConditions.visibilityOfElementLocated(By.id("notification-history-title")));
        assertThat(title.getText()).isEqualTo("Historial de notificaciones");
    }

    private static boolean isSignedIn() {
        return !driver.getCurrentUrl().contains("/login") && !driver.findElements(BELL).isEmpty();
    }
}
