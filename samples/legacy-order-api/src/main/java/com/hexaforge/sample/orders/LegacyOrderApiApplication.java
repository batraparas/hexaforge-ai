package com.hexaforge.sample.orders;

import com.hexaforge.sample.orders.config.SampleProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(SampleProperties.class)
public class LegacyOrderApiApplication {

  public static void main(String[] args) {
    SpringApplication.run(LegacyOrderApiApplication.class, args);
  }
}
