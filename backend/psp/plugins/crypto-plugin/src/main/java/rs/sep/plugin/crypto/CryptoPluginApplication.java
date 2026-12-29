package rs.sep.plugin.crypto;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CryptoPluginApplication {

    public static void main(String[] args) {
        SpringApplication.run(CryptoPluginApplication.class, args);
    }
}
