package com.naukri.updater.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Component
public class AppLogger {

    @Value("${app.log.path}")
    private String logFilePath;

    private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @PostConstruct
    public void init() {
        log("Application started. Logger initialized.");
    }

    public void log(String message) {
        String timestamp = LocalDateTime.now().format(formatter);
        String formattedMessage = String.format("[%s] %s", timestamp, message);

        // Log to console
        System.out.println(formattedMessage);

        // Log to file
        try (FileWriter fw = new FileWriter(logFilePath, true);
             PrintWriter pw = new PrintWriter(fw)) {
            pw.println(formattedMessage);
        } catch (IOException e) {
            System.err.println("Failed to write to log file: " + e.getMessage());
        }
    }

    public void logError(String message, Throwable throwable) {
        String timestamp = LocalDateTime.now().format(formatter);
        String formattedMessage = String.format("[%s] ERROR: %s - %s", timestamp, message, throwable.getMessage());

        System.err.println(formattedMessage);

        try (FileWriter fw = new FileWriter(logFilePath, true);
             PrintWriter pw = new PrintWriter(fw)) {
            pw.println(formattedMessage);
            if (throwable != null) {
                throwable.printStackTrace(pw);
            }
        } catch (IOException e) {
            System.err.println("Failed to write error to log file: " + e.getMessage());
        }
    }
}
