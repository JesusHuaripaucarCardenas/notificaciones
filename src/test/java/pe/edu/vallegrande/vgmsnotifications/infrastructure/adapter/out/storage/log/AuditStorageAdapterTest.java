package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.storage.log;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AuditStorageAdapterTest {

    private final AuditStorageAdapter adapter = new AuditStorageAdapter();

    @Test
    @DisplayName("registra quién, qué recurso, organización, resultado y correlación, sin datos personales")
    void writesStructuredLine(CapturedOutput output) {
        RequestIdentity actor = new RequestIdentity("sub-1", List.of("sub-1"), List.of("ADMIN"),
                "org-1", "Ana Pérez Soto", "ADMIN");

        StepVerifier.create(adapter.record(AuditEvent.of(AuditEvent.Action.NOTIFICATION_DEACTIVATE, actor,
                                "n-1", AuditEvent.Result.SUCCESS))
                        .contextWrite(context -> context.put(Constants.CORRELATION_ID_CONTEXT_KEY, "corr-12345")))
                .verifyComplete();

        assertThat(output.getOut())
                .contains("action=NOTIFICATION_DEACTIVATE", "result=SUCCESS", "actor=sub-1",
                        "organization=org-1", "resource=n-1", "correlationId=corr-12345")
                .doesNotContain("Ana Pérez Soto");
    }

    @Test
    @DisplayName("sin correlación ni recurso, deja un guion en vez de fallar")
    void missingValuesAreDashes(CapturedOutput output) {
        StepVerifier.create(adapter.record(AuditEvent.of(AuditEvent.Action.NOTIFICATION_CREATE, null,
                null, AuditEvent.Result.FAILURE))).verifyComplete();

        assertThat(output.getOut()).contains("actor=-", "resource=-", "correlationId=-");
    }

    @Test
    @DisplayName("si no se puede escribir la auditoría, la falla queda registrada y el error se propaga")
    void writeFailureIsReported(CapturedOutput output) {
        AuditStorageAdapter failing = new AuditStorageAdapter() {
            @Override
            protected void write(AuditEvent event, String correlationId) {
                throw new IllegalStateException("disco lleno en /var/log/secreto");
            }
        };

        StepVerifier.create(failing.record(AuditEvent.of(AuditEvent.Action.NOTIFICATION_MARK_READ, null,
                "n-9", AuditEvent.Result.SUCCESS))).expectError(IllegalStateException.class).verify();

        assertThat(output.getOut())
                .contains("AUDIT_WRITE_FAILED", "action=NOTIFICATION_MARK_READ", "resource=n-9",
                        "tipo=java.lang.IllegalStateException")
                .doesNotContain("disco lleno");
    }
}
