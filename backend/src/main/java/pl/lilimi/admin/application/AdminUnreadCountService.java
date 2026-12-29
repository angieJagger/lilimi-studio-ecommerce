package pl.lilimi.admin.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.inquiry.persistence.InquiryReadRepository;
import pl.lilimi.order.persistence.OrderReadRepository;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class AdminUnreadCountService {

  private final OrderReadRepository orderReads;
  private final InquiryReadRepository inquiryReads;

  public AdminUnreadCountService(
    OrderReadRepository orderReads,
    InquiryReadRepository inquiryReads
  ) {
    this.orderReads = orderReads;
    this.inquiryReads = inquiryReads;
  }

  public UnreadCounts countUnread(UUID administratorId) {
    return new UnreadCounts(
      orderReads.countUnread(administratorId),
      inquiryReads.countUnread(administratorId)
    );
  }

  public record UnreadCounts(long orders, long inquiries) {
  }
}
