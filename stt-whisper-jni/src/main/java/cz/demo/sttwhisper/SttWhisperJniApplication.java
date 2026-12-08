package cz.demo.sttwhisper;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SttWhisperJniApplication {

    public static void main(String[] args) {
        int exitCode = SpringApplication.exit(SpringApplication.run(SttWhisperJniApplication.class, args));
        System.exit(exitCode);
    }
}
