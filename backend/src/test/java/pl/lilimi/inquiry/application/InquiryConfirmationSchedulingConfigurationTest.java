package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.scheduling.TaskScheduler;

import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.shared.mail.InquiryConfirmationProperties;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class InquiryConfirmationSchedulingConfigurationTest {

  private static final Instant NOW =
    Instant.parse("2026-12-25T10:00:00Z");

  private static final Clock CLOCK =
    Clock.fixed(NOW, ZoneOffset.UTC);

  private final InquiryConfirmationSchedulingConfiguration configuration =
    new InquiryConfirmationSchedulingConfiguration();

  @Mock
  private InquiryConfirmationListener listener;

  @Mock
  private TaskScheduler scheduler;

  @Mock
  private ApplicationReadyEvent event;

  @Mock
  private InquiryConfirmationEmailProcessor processor;

  @Mock
  private InquiryConfirmationEmailRepository queue;

  @Test
  void shouldScheduleRecoveryWithConfiguredInterval() {
    var properties = new InquiryConfirmationProperties(true, 20, 75, 3);

    var recovery = configuration.inquiryConfirmationRecovery(
      listener,
      properties,
      scheduler,
      CLOCK
    );

    verifyNoInteractions(scheduler, listener);

    recovery.onApplicationEvent(event);

    verify(scheduler).scheduleWithFixedDelay(
      any(Runnable.class),
      eq(NOW.plus(Duration.ofMinutes(20))),
      eq(Duration.ofMinutes(20))
    );

    verifyNoMoreInteractions(scheduler);
    verifyNoInteractions(listener);
  }

  @Test
  void shouldTriggerRecoveryWhenScheduledTaskRuns() {
    var properties = new InquiryConfirmationProperties(true, 10, 30, 3);

    var recovery = configuration.inquiryConfirmationRecovery(
      listener,
      properties,
      scheduler,
      CLOCK
    );

    recovery.onApplicationEvent(event);

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).scheduleWithFixedDelay(
      task.capture(),
      eq(NOW.plus(Duration.ofMinutes(10))),
      eq(Duration.ofMinutes(10))
    );

    task.getValue().run();

    verify(listener).recoverDueConfirmations();
    verifyNoMoreInteractions(listener);
  }

  @Test
  void shouldPassConfiguredBatchSizeToListener() {
    var properties = new InquiryConfirmationProperties(true, 10, 75, 3);

    var configuredListener = configuration.inquiryConfirmationListener(
      processor,
      queue,
      scheduler,
      CLOCK,
      properties
    );

    configuredListener.recoverAfterRestart();
    configuredListener.recoverDueConfirmations();

    verify(queue).findUnfinishedBatch(Optional.empty(), 75);
    verify(queue).findDueConfirmations(NOW, Optional.empty(), 75);
    verifyNoMoreInteractions(queue);
    verifyNoInteractions(processor, scheduler);
  }
}
