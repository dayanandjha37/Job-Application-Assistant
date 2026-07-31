package org.djsoftwares.resumetransformer.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class ResumeGeneratorService {

    private static final Path OUTPUT_DIR = Path.of("generated-resumes");

    @Autowired
    PdfGeneratorService pdfGeneratorService;
    @Autowired
    LatexGeneratorService latexGeneratorService;

    public void generateResumeByUserPhoneNumberAndJobDescription(String phoneNumber, String jobDescription) {
        String latexCode = latexGeneratorService.generateResumeByUserPhoneNumberAndJobDescription(phoneNumber, jobDescription);
        try {
            byte[] pdf = pdfGeneratorService.generatePdf(latexCode);
            savePdf(pdf);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void savePdf(byte[] pdf) throws IOException {
        Files.createDirectories(OUTPUT_DIR);
        Path output = OUTPUT_DIR.resolve("resume-" + System.currentTimeMillis() + ".pdf");
        Files.write(output, pdf);
    }
}
