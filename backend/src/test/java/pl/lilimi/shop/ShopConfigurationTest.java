package pl.lilimi.shop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.validation.FieldError;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.StandardEnvironment;

import pl.lilimi.shared.mail.InquiryConfirmationProperties;
import pl.lilimi.shared.mail.MailSenderConfiguration;
import pl.lilimi.shared.mail.MailSenderProperties;

import static org.assertj.core.api.Assertions.assertThat;

class ShopConfigurationTest {

  private final ApplicationContextRunner contextRunner =
    new ApplicationContextRunner()
      .withInitializer(context -> {
        var sources = context.getEnvironment().getPropertySources();

        sources.remove(
          StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME
        );
        sources.remove(
          StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME
        );
      })
      .withUserConfiguration(
        TestConfiguration.class,
        ShopConfiguration.class,
        MailSenderConfiguration.class
      );

  @Configuration(proxyBeanMethods = false)
  @PropertySource(value = "classpath:application.properties", encoding = "UTF-8")
  static class TestConfiguration {
  }

  @Test
  void shouldLoadDefaultShopConfiguration() {
    contextRunner.run(context -> {
      assertThat(context).hasNotFailed();

      var shop = context.getBean(ShopProperties.class);

      assertThat(shop.name()).isEqualTo("Lilimi Studio");
      assertThat(shop.contactEmail())
        .isEqualTo("contact@lilimistudio.com");
      assertThat(shop.demo()).isTrue();
    });
  }

  @Test
  void shouldUseShopContactEmailAsDefaultSender() {
    contextRunner
      .withPropertyValues(
        "lilimi.shop.contact-email=support@example.com"
      )
      .run(context -> {
        assertThat(context).hasNotFailed();

        var mail = context.getBean(MailSenderProperties.class);

        assertThat(mail.from()).isEqualTo("support@example.com");
      });
  }

  @Test
  void shouldAllowSeparateMailSender() {
    contextRunner
      .withPropertyValues(
        "lilimi.shop.contact-email=support@example.com",
        "lilimi.mail.from=noreply@example.com"
      )
      .run(context -> {
        assertThat(context).hasNotFailed();

        var shop = context.getBean(ShopProperties.class);
        var mail = context.getBean(MailSenderProperties.class);

        assertThat(shop.contactEmail())
          .isEqualTo("support@example.com");
        assertThat(mail.from())
          .isEqualTo("noreply@example.com");
      });
  }

  @Test
  void shouldLoadDefaultInquiryConfirmationConfiguration() {
    contextRunner.run(context -> {
      assertThat(context).hasNotFailed();

      var properties = context.getBean(InquiryConfirmationProperties.class);

      assertThat(properties.enabled()).isFalse();
      assertThat(properties.recoveryIntervalMinutes()).isEqualTo(15);
      assertThat(properties.recoveryBatchSize()).isEqualTo(50);
      assertThat(properties.recipientLimitPerHour()).isEqualTo(3);
    });
  }

  @Test
  void shouldLoadDefaultOrderLimits() {
    contextRunner.run(context -> {
      assertThat(context).hasNotFailed();

      var limits = context.getBean(OrderLimitProperties.class);

      assertThat(limits.maxItemQuantity()).isEqualTo(100);
      assertThat(limits.maxTotalQuantity()).isEqualTo(500);
    });
  }

  @Test
  void shouldAllowCustomOrderLimits() {
    contextRunner
      .withPropertyValues(
        "ORDER_MAX_ITEM_QUANTITY=25",
        "ORDER_MAX_TOTAL_QUANTITY=150"
      )
      .run(context -> {
        assertThat(context).hasNotFailed();

        var limits = context.getBean(OrderLimitProperties.class);

        assertThat(limits.maxItemQuantity()).isEqualTo(25);
        assertThat(limits.maxTotalQuantity()).isEqualTo(150);
      });
  }

  @Test
  void shouldAllowEqualItemAndTotalQuantityLimits() {
    contextRunner
      .withPropertyValues(
        "lilimi.shop.order-limits.max-item-quantity=50",
        "lilimi.shop.order-limits.max-total-quantity=50"
      )
      .run(context -> {
        assertThat(context).hasNotFailed();

        var limits = context.getBean(OrderLimitProperties.class);

        assertThat(limits.maxItemQuantity()).isEqualTo(50);
        assertThat(limits.maxTotalQuantity()).isEqualTo(50);
      });
  }

  @ParameterizedTest
  @CsvSource({
    "lilimi.shop.name=, name",
    "lilimi.shop.contact-email=, contactEmail",
    "lilimi.shop.contact-email=invalid-email, contactEmail",
    "lilimi.mail.from=, from",
    "lilimi.mail.from=invalid-email, from",
    "lilimi.mail.inquiry-confirmation.recovery-interval-minutes=0, recoveryIntervalMinutes",
    "lilimi.mail.inquiry-confirmation.recovery-batch-size=0, recoveryBatchSize",
    "lilimi.mail.inquiry-confirmation.recovery-batch-size=501, recoveryBatchSize",
    "lilimi.mail.inquiry-confirmation.recipient-limit-per-hour=0, recipientLimitPerHour",
    "lilimi.mail.inquiry-confirmation.recipient-limit-per-hour=-1, recipientLimitPerHour",
    "lilimi.shop.order-limits.max-item-quantity=0, maxItemQuantity",
    "lilimi.shop.order-limits.max-item-quantity=-1, maxItemQuantity",
    "lilimi.shop.order-limits.max-total-quantity=0, maxTotalQuantity",
    "lilimi.shop.order-limits.max-total-quantity=-1, maxTotalQuantity",
    "lilimi.shop.order-limits.max-item-quantity=501, quantityLimitConsistent"
  })
  void shouldRejectInvalidConfiguration(
    String property,
    String expectedField
  ) {
    contextRunner
      .withPropertyValues(
        "lilimi.mail.from=sender@example.com",
        property
      )
      .run(context -> {
        assertThat(context).hasFailed();

        assertThat(context.getStartupFailure())
          .rootCause()
          .isInstanceOfSatisfying(
            BindValidationException.class,
            exception -> assertThat(
              exception.getValidationErrors().getAllErrors()
            ).anyMatch(error ->
              error instanceof FieldError fieldError
                && fieldError.getField().equals(expectedField)
            )
          );
      });
  }
}
