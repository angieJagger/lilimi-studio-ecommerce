package pl.lilimi.shared.mail;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
  MailSenderProperties.class,
  InquiryConfirmationProperties.class,
  AccountEmailProperties.class
})
public class MailSenderConfiguration {
}
