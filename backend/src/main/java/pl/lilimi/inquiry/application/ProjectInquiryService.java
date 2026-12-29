package pl.lilimi.inquiry.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import pl.lilimi.catalog.ProductRepository;
import pl.lilimi.inquiry.api.CreateInquiryRequest;
import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.notification.admin.AdminNotificationQueue;
import pl.lilimi.shared.mail.InquiryConfirmationProperties;

@Service
@Validated
public class ProjectInquiryService {

  private final ProjectInquiryRepository inquiries;
  private final ProductRepository products;
  private final AdminNotificationQueue adminNotifications;
  private final InquiryConfirmationEmailRepository confirmationEmails;
  private final InquiryConfirmationProperties confirmationProperties;
  private final InquiryConfirmationRateLimiter confirmationRateLimiter;
  private final ApplicationEventPublisher eventPublisher;

  public ProjectInquiryService(
    ProjectInquiryRepository inquiries,
    ProductRepository products,
    AdminNotificationQueue adminNotifications,
    InquiryConfirmationEmailRepository confirmationEmails,
    ApplicationEventPublisher eventPublisher,
    InquiryConfirmationProperties confirmationProperties,
    InquiryConfirmationRateLimiter confirmationRateLimiter
  ) {
    this.inquiries = inquiries;
    this.products = products;
    this.adminNotifications = adminNotifications;
    this.confirmationEmails = confirmationEmails;
    this.eventPublisher = eventPublisher;
    this.confirmationProperties = confirmationProperties;
    this.confirmationRateLimiter = confirmationRateLimiter;
  }

  @Transactional
  public ProjectInquiry createInquiry(
    @NotNull @Valid CreateInquiryRequest request
  ) {
    String productId = request.productId();

    if (productId != null && !productId.isBlank()) {
      productId = productId.trim();

      products.findByIdAndActiveTrue(productId)
        .orElseThrow(() ->
          new InquiryProductUnavailableException(
            request.productId().trim()
          )
        );
    }

    var inquiry = new ProjectInquiry(
      request.language(),
      request.name(),
      request.email(),
      request.projectType(),
      request.description(),
      request.inspirationUrl(),
      productId
    );

    var saved = inquiries.saveAndFlush(inquiry);

    adminNotifications.enqueueInquiry(saved.getId());

    if (confirmationProperties.enabled()
      && confirmationRateLimiter.tryReserve(saved)
      && confirmationEmails.enqueue(saved.getId())) {
      eventPublisher.publishEvent(
        new InquiryConfirmationRequested(saved.getId())
      );
    }

    return saved;
  }
}
