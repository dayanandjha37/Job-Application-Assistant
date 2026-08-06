package org.djsoftwares.resumetransformer.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
public class ResumeGeneratorService {

    /**
     * Directory where generated resume PDFs are written. Configurable so external
     * consumers (e.g. the Indeed auto-applier) know exactly where to pick them up.
     */
    @Value("${resume.output.dir:generated-resumes}")
    private String outputDir;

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
        Path outputDirectory = Paths.get(outputDir);
        Files.createDirectories(outputDirectory);
        Path output = outputDirectory.resolve("resume-" + System.currentTimeMillis() + ".pdf");
        Files.write(output, pdf);
    }
}
