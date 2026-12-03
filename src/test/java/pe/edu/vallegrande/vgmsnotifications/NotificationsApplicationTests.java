package pe.edu.vallegrande.vgmsnotifications;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationsForRolesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.repository.NotificationRepository;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller.ActivityRest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller.AdminNotificationRest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller.NotificationRest;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.config.SchedulingConfig;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
		"notifications.poll-initial-delay-ms=3600000"
})
class NotificationsApplicationTests {

	@Test
	@DisplayName("el contexto levanta con las tres capas del estándar conectadas")
	void contextLoads(ApplicationContext context) {
		assertThat(context).isNotNull();
		assertThat(context.getBean(FindNotificationsForRolesUseCase.class)).isNotNull();
		assertThat(context.getBean(NotificationRepositoryPort.class)).isNotNull();
		assertThat(context.getBean(NotificationRest.class)).isNotNull();
		assertThat(context.getBean(AdminNotificationRest.class)).isNotNull();
		assertThat(context.getBean(ActivityRest.class)).isNotNull();
		assertThat(context.getBean(SweepSourcesUseCase.class)).isNotNull();
		assertThat(context.getBean(SchedulingConfig.class)).isNotNull();
	}

	@Test
	@DisplayName("el repositorio Spring Data queda registrado como ReactiveCrudRepository")
	void repositoryIsSpringData(ApplicationContext context) {
		NotificationRepository repository = context.getBean(NotificationRepository.class);

		assertThat(repository).isNotNull();
		assertThat(repository).isInstanceOf(
				org.springframework.data.repository.reactive.ReactiveCrudRepository.class);
	}
}
