package org.example.logisticsservice.async;

import org.example.logisticsservice.async.AsyncTestSupport.ControllableCall;
import org.example.logisticsservice.config.AsyncConfig;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.mapper.ShipmentMapper;
import org.example.logisticsservice.notification.ShipmentNotificationService;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.example.logisticsservice.service.ShipmentService;
import org.example.logisticsservice.service.impl.ShipmentServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.example.logisticsservice.async.AsyncTestSupport.awaitCondition;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * ЛР5, «запустив і забув»: створення відправлення → лист водію у фоні.
 * <p>
 * Справжні {@code ShipmentServiceImpl}, {@code @Async}-проксі і пул {@code logisticsTaskExecutor}.
 * Замінено лише репозиторій (mock) і «SMTP-сервер» (керований виклик із засувкою).
 * Сценарії 1 (не блокує) і 4 (збій {@code @Async void} фіксує AsyncUncaughtExceptionHandler).
 */
@SpringJUnitConfig(FireAndForgetNotificationTest.Config.class)
class FireAndForgetNotificationTest {

    @Configuration
    @Import(AsyncConfig.class)
    static class Config {

        @Bean
        ControllableCall smtpCall() {
            return new ControllableCall();
        }

        @Bean
        ShipmentNotificationService shipmentNotificationService(ControllableCall smtpCall) {
            return new ShipmentNotificationService(smtpCall);
        }

        @Bean
        ShipmentRepository shipmentRepository() {
            return mock(ShipmentRepository.class);
        }

        @Bean
        ShipmentMapper shipmentMapper() {
            return mock(ShipmentMapper.class);
        }

        @Bean
        ShipmentServiceImpl shipmentService(ShipmentRepository repository, ShipmentMapper mapper,
                                            ShipmentNotificationService notificationService) {
            return new ShipmentServiceImpl(repository, mapper, notificationService);
        }
    }

    @Autowired
    private ShipmentService shipmentService;

    @Autowired
    private ControllableCall smtpCall;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private ShipmentMapper shipmentMapper;

    @Autowired
    private LoggingAsyncUncaughtExceptionHandler exceptionHandler;

    @Autowired
    @Qualifier(AsyncConfig.EXECUTOR)
    private ThreadPoolTaskExecutor executor;

    private final CountDownLatch smtpRelease = new CountDownLatch(1);
    private final CountDownLatch smtpStarted = new CountDownLatch(1);

    private final CreateShipmentDto createDto = CreateShipmentDto.builder()
            .trackingNumber("TRK-ASYNC-1").senderLocation("Київ").destination("Львів")
            .weight(12.0).cargoType(CargoType.STANDARD).assignedDriver("Олександр Коваленко").build();
    private final Shipment entity = Shipment.builder().id(1L).trackingNumber("TRK-ASYNC-1").build();
    private final ShipmentResponseDto responseDto = ShipmentResponseDto.builder()
            .id(1L).trackingNumber("TRK-ASYNC-1").status(ShipmentStatus.CREATED)
            .assignedDriver("Олександр Коваленко").build();

    @BeforeEach
    void setUp() {
        smtpCall.reset();
        reset(shipmentRepository, shipmentMapper);
        when(shipmentRepository.existsByTrackingNumber(any())).thenReturn(false);
        when(shipmentMapper.toEntity(any(CreateShipmentDto.class))).thenReturn(entity);
        when(shipmentRepository.save(any())).thenReturn(entity);
        when(shipmentMapper.toDto(entity)).thenReturn(responseDto);
    }

    @AfterEach
    void tearDown() {
        smtpRelease.countDown();
        AsyncTestSupport.awaitIdle(executor);
    }

    @Test
    @DisplayName("Scenario 1: createShipment returns BEFORE the slow email is sent; email finishes later in logistics-async-* thread")
    void createShipment_returnsBeforeSlowNotificationCompletes() throws Exception {
        // Arrange: «SMTP-сервер» тримає з'єднання, доки тест не відпустить засувку
        CountDownLatch smtpFinished = new CountDownLatch(1);
        smtpCall.set(() -> {
            smtpStarted.countDown();
            ControllableCall.blockUntil(smtpRelease).run();
            smtpFinished.countDown();
        });

        // Act: доменна операція (викликач)
        ShipmentResponseDto result = shipmentService.createShipment(createDto);

        // Assert: операція вже повернула результат, а лист ще не завершено
        assertThat(result.getTrackingNumber()).isEqualTo("TRK-ASYNC-1");
        assertThat(smtpFinished.getCount()).as("email must not be finished yet").isEqualTo(1);
        assertThat(smtpStarted.await(2, TimeUnit.SECONDS)).as("email started in background").isTrue();

        // Відпускаємо «SMTP» → лист завершується пізніше, у потоці нашого пулу
        smtpRelease.countDown();
        assertThat(smtpFinished.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(smtpCall.threads()).singleElement().asString()
                .startsWith(AsyncConfig.THREAD_PREFIX)
                .isNotEqualTo(Thread.currentThread().getName());
    }

    @Test
    @DisplayName("Scenario 4 (void): SMTP failure does not break createShipment; AsyncUncaughtExceptionHandler records it")
    void failingVoidAsync_isRecordedByUncaughtExceptionHandler() {
        // Arrange: SMTP-сервер упаде
        long failuresBefore = exceptionHandler.failureCount();
        smtpCall.set(() -> {
            throw new IllegalStateException("SMTP server unavailable");
        });

        // Act: викликач помилки не бачить
        ShipmentResponseDto result = shipmentService.createShipment(createDto);

        // Assert: запит успішний, а збій НЕ прихований — зафіксований обробником
        assertThat(result.getId()).isEqualTo(1L);
        awaitCondition(() -> exceptionHandler.failureCount() == failuresBefore + 1,
                Duration.ofSeconds(2), "failure recorded");
        assertThat(exceptionHandler.lastFailure())
                .startsWith("ShipmentNotificationService.sendShipmentNotification in " + AsyncConfig.THREAD_PREFIX)
                .endsWith("IllegalStateException: SMTP server unavailable");
    }
}
