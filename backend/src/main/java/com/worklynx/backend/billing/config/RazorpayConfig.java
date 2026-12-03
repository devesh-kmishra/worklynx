package com.worklynx.backend.billing.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

@Configuration
@EnableConfigurationProperties(RazorpayProperties.class)
public class RazorpayConfig {

  @Bean
  public RazorpayClient razorpayClient(
      RazorpayProperties properties) throws RazorpayException {

    if (!StringUtils.hasText(properties.keyId()) || !StringUtils.hasText(properties.keySecret())) {

      throw new IllegalStateException(
          "Razorpay API credentials are not configured.");
    }

    return new RazorpayClient(
        properties.keyId(), properties.keySecret());
  }
}
