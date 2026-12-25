package pl.lilimi.inquiry.application;

public final class InquiryMailSenderUnavailableException
  extends RuntimeException {

  public InquiryMailSenderUnavailableException() {
    super("INQUIRY_CONFIRMATION_SMTP_UNAVAILABLE");
  }
}
