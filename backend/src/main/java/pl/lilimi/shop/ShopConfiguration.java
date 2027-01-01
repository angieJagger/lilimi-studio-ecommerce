package pl.lilimi.shop;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
  ShopProperties.class,
  PublicSiteProperties.class,
  OrderLimitProperties.class
})
public class ShopConfiguration {
}
