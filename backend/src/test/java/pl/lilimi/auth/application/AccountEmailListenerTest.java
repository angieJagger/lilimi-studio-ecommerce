package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;

import java.util.ArrayDeque;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AccountEmailListenerTest {

  private static final UUID EMAIL_ID = UUID.randomUUID();

  @Mock
  private AccountEmailProcessor processor;

  private ArrayDeque<Runnable> tasks;
  private AccountEmailListener listener;

  @BeforeEach
  void setUp() {
    tasks = new ArrayDeque<>();
    listener = new AccountEmailListener(processor, tasks::addLast);
  }

  @Test
  void shouldScheduleEmailWithoutProcessingItImmediately() {
    listener.onEmailRequested(
      new AccountEmailRequested(EMAIL_ID)
    );

    assertThat(tasks).hasSize(1);
    verifyNoInteractions(processor);

    tasks.removeFirst().run();

    verify(processor).process(EMAIL_ID);
  }

  @Test
  void shouldRejectDuplicateWhileEmailIsScheduled() {
    assertThat(listener.submit(EMAIL_ID)).isTrue();
    assertThat(listener.submit(EMAIL_ID)).isFalse();

    assertThat(tasks).hasSize(1);

    tasks.removeFirst().run();

    verify(processor).process(EMAIL_ID);
  }

  @Test
  void shouldAllowDifferentEmailsToBeScheduled() {
    var anotherId = UUID.randomUUID();

    assertThat(listener.submit(EMAIL_ID)).isTrue();
    assertThat(listener.submit(anotherId)).isTrue();

    assertThat(tasks).hasSize(2);

    tasks.removeFirst().run();
    tasks.removeFirst().run();

    verify(processor).process(EMAIL_ID);
    verify(processor).process(anotherId);
  }

  @Test
  void shouldAllowReschedulingAfterSuccessfulExecution() {
    assertThat(listener.submit(EMAIL_ID)).isTrue();

    tasks.removeFirst().run();

    assertThat(listener.submit(EMAIL_ID)).isTrue();

    tasks.removeFirst().run();

    verify(processor, times(2)).process(EMAIL_ID);
  }

  @Test
  void shouldReleaseScheduledEmailAfterProcessingFailure() {
    doThrow(new IllegalStateException("Processing failed"))
      .doNothing()
      .when(processor).process(EMAIL_ID);

    assertThat(listener.submit(EMAIL_ID)).isTrue();

    assertThatCode(() -> tasks.removeFirst().run())
      .doesNotThrowAnyException();

    assertThat(listener.submit(EMAIL_ID)).isTrue();

    tasks.removeFirst().run();

    verify(processor, times(2)).process(EMAIL_ID);
  }

  @Test
  void shouldReleaseScheduledEmailAfterExecutorRejection() {
    var rejectNext = new AtomicBoolean(true);

    TaskExecutor executor = task -> {
      if (rejectNext.getAndSet(false)) {
        throw new RejectedExecutionException("Executor unavailable");
      }

      tasks.addLast(task);
    };

    var retryableListener = new AccountEmailListener(
      processor,
      executor
    );

    assertThat(retryableListener.submit(EMAIL_ID)).isFalse();
    assertThat(tasks).isEmpty();

    assertThat(retryableListener.submit(EMAIL_ID)).isTrue();
    assertThat(tasks).hasSize(1);

    tasks.removeFirst().run();

    verify(processor).process(EMAIL_ID);
  }

  @Test
  void shouldRejectMissingEmailId() {
    assertThatThrownBy(() -> listener.submit(null))
      .isInstanceOf(NullPointerException.class)
      .hasMessage("Email ID is required");

    assertThat(tasks).isEmpty();
    verifyNoInteractions(processor);
  }

  @Test
  void shouldRejectEventWithoutEmailId() {
    assertThatThrownBy(() -> new AccountEmailRequested(null))
      .isInstanceOf(NullPointerException.class)
      .hasMessage("Email ID is required");
  }
}
