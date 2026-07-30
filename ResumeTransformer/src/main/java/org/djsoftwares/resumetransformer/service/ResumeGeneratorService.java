package org.djsoftwares.resumetransformer.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ResumeGeneratorService {

    @Autowired
    PdfGeneratorService pdfGeneratorService;
    @Autowired
    LatexGeneratorService latexGeneratorService;

    public void generateResumeByUserPhoneNumberAndJobDescription(String phoneNumber, String jobDescription) {
        String latexCode = latexGeneratorService.generateResumeByUserPhoneNumberAndJobDescription(phoneNumber, jobDescription);
        try {
            pdfGeneratorService.generatePdf(latexCode);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
