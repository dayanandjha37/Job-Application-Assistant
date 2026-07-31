package org.djsoftwares.resumetransformer.service;

import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

@Service
public class PdfGeneratorService {

    private static final long TIMEOUT_SECONDS = 30;

    public byte[] generatePdf(String latexCode) throws Exception {


        Path tempDir = Files.createTempDirectory("latex-");

        try {

            Path texFile = tempDir.resolve("resumeSWE.tex");
            Files.writeString(texFile, latexCode, StandardCharsets.UTF_8);

            ProcessBuilder processBuilder = new ProcessBuilder("docker", "run", "--rm", "-v", tempDir.toAbsolutePath() + ":/work", "-w", "/work", "texlive/texlive:latest", "pdflatex", "-interaction=nonstopmode", "-halt-on-error", "resumeSWE.tex");
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();

            ByteArrayOutputStream output = new ByteArrayOutputStream();

            try (InputStream is = process.getInputStream()) {
                is.transferTo(output);
            }

            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (!finished) {
                process.destroyForcibly();
                throw new RuntimeException("LaTeX compilation timed out.");
            }

            if (process.exitValue() != 0) {
                throw new RuntimeException("LaTeX compilation failed.\n\n" + output.toString(StandardCharsets.UTF_8));
            }

            Path pdf = tempDir.resolve("resumeSWE.pdf");

            if (!Files.exists(pdf)) {
                throw new RuntimeException("PDF was not generated.");
            }

            return Files.readAllBytes(pdf);

        } finally {

            deleteDirectory(tempDir);

        }
    }

    private void deleteDirectory(Path directory) {

        if (directory == null || !Files.exists(directory)) {
            return;
        }

        try {
            Files.walk(directory).sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}