package cz.demo.sttapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SttAppApplication {

    public static void main(String[] args) {
        int exitCode = SpringApplication.exit(SpringApplication.run(SttAppApplication.class, args));
        System.exit(exitCode);
    }
}
