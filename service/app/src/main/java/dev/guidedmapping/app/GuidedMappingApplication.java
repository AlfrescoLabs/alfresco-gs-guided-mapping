package dev.guidedmapping.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "dev.guidedmapping")
@EnableScheduling
public class GuidedMappingApplication {

    public static void main(String[] args) {
        SpringApplication.run(GuidedMappingApplication.class, args);
    }
}
