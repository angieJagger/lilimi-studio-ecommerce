package pl.lilimi.admin.api;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.lilimi.admin.application.AdminUnreadCountService;
import pl.lilimi.admin.application.AdminUnreadCountService.UnreadCounts;
import pl.lilimi.auth.application.CurrentAccountService;

@RestController
@RequestMapping("/api/admin/unread-counts")
public class AdminUnreadCountController {

  private final AdminUnreadCountService counts;
  private final CurrentAccountService currentAccount;

  public AdminUnreadCountController(
    AdminUnreadCountService counts,
    CurrentAccountService currentAccount
  ) {
    this.counts = counts;
    this.currentAccount = currentAccount;
  }

  @GetMapping
  public ResponseEntity<UnreadCounts> countUnread(
    Authentication authentication
  ) {
    var administratorId =
      currentAccount.requireAdministratorId(authentication);

    return ResponseEntity.ok()
      .cacheControl(CacheControl.noStore())
      .body(counts.countUnread(administratorId));
  }
}
