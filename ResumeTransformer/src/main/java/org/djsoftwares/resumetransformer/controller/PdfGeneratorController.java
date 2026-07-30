package org.djsoftwares.resumetransformer.controller;


import lombok.RequiredArgsConstructor;
import org.djsoftwares.resumetransformer.service.PdfGeneratorService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/latex")
@RequiredArgsConstructor
public class PdfGeneratorController {

    private final PdfGeneratorService pdfGeneratorService;

    @PostMapping(value = "/pdf", consumes = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<byte[]> generatePdf(@RequestBody String latex) throws Exception {

        byte[] pdf = pdfGeneratorService.generatePdf(latex);

        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=output.pdf").contentType(MediaType.APPLICATION_PDF).body(pdf);
    }
}
