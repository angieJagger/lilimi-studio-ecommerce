package pl.lilimi.shop;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "lilimi")
public record PublicSiteProperties(String publicBaseUrl) {

  public PublicSiteProperties {
    if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
      throw new IllegalArgumentException("Public base URL is required");
    }

    var uri = URI.create(publicBaseUrl.strip());
    boolean localHttp = "http".equalsIgnoreCase(uri.getScheme())
      && ("localhost".equalsIgnoreCase(uri.getHost())
        || "127.0.0.1".equals(uri.getHost()));

    if (uri.getHost() == null
      || (!"https".equalsIgnoreCase(uri.getScheme()) && !localHttp)
      || uri.getRawUserInfo() != null
      || uri.getRawQuery() != null
      || uri.getRawFragment() != null
      || uri.getPort() == 0 || uri.getPort() > 65535
      || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))) {
      throw new IllegalArgumentException("Invalid public base URL");
    }

    publicBaseUrl = uri.getScheme() + "://" + uri.getRawAuthority();
  }
}
