package pl.lilimi.inquiry.application;

import java.util.Objects;
import java.util.UUID;

public record InquiryConfirmationRequested(UUID inquiryId) {

  public InquiryConfirmationRequested {
    Objects.requireNonNull(inquiryId, "Inquiry ID is required");
  }
}
