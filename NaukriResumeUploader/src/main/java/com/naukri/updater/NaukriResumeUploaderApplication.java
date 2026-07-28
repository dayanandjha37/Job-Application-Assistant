package com.naukri.updater;

import com.naukri.updater.service.NaukriService;
import com.naukri.updater.util.AppLogger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NaukriResumeUploaderApplication {

    public static void main(String[] args) {
        SpringApplication.run(NaukriResumeUploaderApplication.class, args);
    }

    /**
     * When {@code app.run.on.startup=true}, the upload flow is triggered immediately on
     * boot — useful for a manual dry-run without waiting for the 3-hour scheduler tick.
     */
    @Bean
    public CommandLineRunner dryRunTrigger(@Autowired NaukriService naukriService,
                                           @Autowired AppLogger appLogger,
                                           @Value("${app.run.on.startup:false}") boolean runOnStartup) {
        return args -> {
            if (runOnStartup) {
                appLogger.log("app.run.on.startup=true — triggering immediate upload (dry run)...");
                naukriService.uploadResume();
            }
        };
    }
}
