package pl.lilimi.order.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import pl.lilimi.order.api.CreateOrderRequest;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.persistence.OrderConfirmationEmailRepository;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.order.persistence.OrderSubmissionRepository;
import pl.lilimi.security.application.PublicFormRateLimiter;
import pl.lilimi.security.turnstile.TurnstileVerifier;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.SerializationFeature;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;


@Service
@Validated
public class OrderSubmissionService {

  private static final int CURRENT_HASH_VERSION = 2;
  private static final int LEGACY_HASH_VERSION = 1;

  private static final JsonMapper LEGACY_MAPPER = JsonMapper.builder()
    .build();

  private static final JsonMapper CURRENT_MAPPER = JsonMapper.builder()
    .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
    .build();
  private final OrderService orderService;
  private final OrderRepository orderRepository;
  private final OrderSubmissionRepository submissionRepository;
  private final OrderConfirmationEmailRepository confirmationEmails;
  private final PublicFormRateLimiter rateLimiter;
  private final TurnstileVerifier turnstileVerifier;

  public OrderSubmissionService(
    OrderService orderService,
    OrderRepository orderRepository,
    OrderSubmissionRepository submissionRepository,
    OrderConfirmationEmailRepository confirmationEmails,
    PublicFormRateLimiter rateLimiter,
    TurnstileVerifier turnstileVerifier
  ) {
    this.orderService = orderService;
    this.orderRepository = orderRepository;
    this.submissionRepository = submissionRepository;
    this.confirmationEmails = confirmationEmails;
    this.rateLimiter = rateLimiter;
    this.turnstileVerifier = turnstileVerifier;
  }

  @Transactional
  public Order submit(
    @NotNull UUID idempotencyKey,
    @NotNull @Valid CreateOrderRequest request
  ) {
    return submitInternal(idempotencyKey, request, null, null, null, null, null);
  }

  @Transactional
  public Order submit(
    @NotNull UUID idempotencyKey,
    @NotNull @Valid CreateOrderRequest request,
    UUID customerAccountId
  ) {
    return submitInternal(idempotencyKey, request, customerAccountId, null, null, null, null);
  }

  @Transactional
  public Order submitFromSource(
    @NotNull UUID idempotencyKey,
    @NotNull @Valid CreateOrderRequest request,
    UUID customerAccountId,
    @NotBlank String source,
    UUID guestOwner,
    String turnstileToken
  ) {
    return submitFromSource(idempotencyKey, request, customerAccountId, source, guestOwner, turnstileToken, null);
  }

  @Transactional
  public Order submitFromSource(
    @NotNull UUID idempotencyKey,
    @NotNull @Valid CreateOrderRequest request,
    UUID customerAccountId,
    @NotBlank String source,
    UUID guestOwner,
    String turnstileToken,
    Long expectedTotal
  ) {
    if (customerAccountId == null) {
      Objects.requireNonNull(guestOwner, "Guest order submission requires a session owner");
    }
    return submitInternal(idempotencyKey, request, customerAccountId, source, guestOwner,
      turnstileToken, expectedTotal);
  }

  private Order submitInternal(
    UUID idempotencyKey,
    CreateOrderRequest request,
    UUID customerAccountId,
    String source,
    UUID guestOwner,
    String turnstileToken,
    Long expectedTotal
  ) {
    String requestHash = hash(request, CURRENT_HASH_VERSION);

    submissionRepository.reserve(
      idempotencyKey,
      requestHash,
      CURRENT_HASH_VERSION,
      guestOwner
    );

    var submission = submissionRepository.lock(idempotencyKey);

    String expectedHash = submission.hashVersion() == CURRENT_HASH_VERSION
      ? requestHash
      : hash(request, submission.hashVersion());

    if (!submission.requestHash().equals(expectedHash)
      || !Objects.equals(submission.guestOwner(), guestOwner)) {
      throw new OrderSubmissionConflictException();
    }

    if (submission.orderId() != null) {
      var existingOrder = orderRepository.findById(
          submission.orderId()
        )
        .orElseThrow(() -> new IllegalStateException(
          "Order referenced by submission does not exist"
        ));

      if (!Objects.equals(
        existingOrder.getCustomerAccountId(),
        customerAccountId
      )) {
        throw new OrderSubmissionConflictException();
      }

      return existingOrder;
    }

    if (source != null) {
      long retryAfter = rateLimiter.reserveOrder(source);

      if (retryAfter > 0) {
        throw new OrderRateLimitExceededException(retryAfter);
      }
    }

    if (guestOwner != null) {
      turnstileVerifier.verify(turnstileToken, "checkout");
    }

    // Only check new orders. A retry must return the order already committed for this key.
    var order = orderService.createOrder(request, customerAccountId, expectedTotal);

    orderRepository.flush();

    submissionRepository.attachOrder(
      idempotencyKey,
      order.getId()
    );

    confirmationEmails.enqueue(order.getId());

    return order;
  }

  private String hash(CreateOrderRequest request, int hashVersion) {
    JsonMapper mapper = switch (hashVersion) {
      case LEGACY_HASH_VERSION -> LEGACY_MAPPER;
      case CURRENT_HASH_VERSION -> CURRENT_MAPPER;
      default -> throw new IllegalStateException(
        "Unsupported order hash version: " + hashVersion
      );
    };

    byte[] json = mapper.writeValueAsBytes(request);

    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
        .digest(json);

      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(
        "SHA-256 is unavailable",
        exception
      );
    }
  }
}
