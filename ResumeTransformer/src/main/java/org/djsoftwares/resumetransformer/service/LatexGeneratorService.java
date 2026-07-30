package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.DTO.ResumeData;
import org.djsoftwares.resumetransformer.entity.Education;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;


@Service
public class LatexGeneratorService {

    private ResumeDataAssemblerService resumeDataAssemblerService;
    private final PdfGeneratorService pdfGeneratorService;

    public LatexGeneratorService(ResumeDataAssemblerService resumeDataAssemblerService, PdfGeneratorService pdfGeneratorService) {
        this.resumeDataAssemblerService = resumeDataAssemblerService;
        this.pdfGeneratorService = pdfGeneratorService;
    }

    public String generateResumeByUserPhoneNumberAndJobDescription(String phoneNumber, String jobDescription) {

        ResumeData resumeData = resumeDataAssemblerService.assembleResumeData(phoneNumber, jobDescription);
        try {
            return generateLatex(resumeData);
//            pdfGeneratorService.generatePdf(tex);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

    }

    public String generateLatex(ResumeData resumeData) throws IOException {

        String latex = loadTemplate();

        latex = replaceUserDetails(latex, resumeData);
        latex = replaceEducation(latex, resumeData);
        latex = replaceExperience(latex, resumeData);
        latex = replaceTechnicalSkills(latex, resumeData);

//        Path output = Path.of("output", "resumeNew.tex");
//
//        Files.createDirectories(output.getParent());
//
//        Files.writeString(output, latex);

        return latex;
    }

    public String loadTemplate() {
        try {
            ClassPathResource resource = new ClassPathResource("/resumeSWE.tex");

            return new String(
                    resource.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8
            );

        } catch (IOException e) {
            throw new RuntimeException("Unable to load resume template.", e);
        }
    }

    private String replaceUserDetails(String latex,
                                      ResumeData resumeData) {

        return latex
                .replace("$name$", resumeData.getUserDetails().getName())
                .replace("$email$", resumeData.getUserDetails().getEmail())
                .replace("$phone$", resumeData.getUserDetails().getPhoneNumber())
                .replace("$linkedin$", resumeData.getUserDetails().getLinkedin())
                .replace("$github$", resumeData.getUserDetails().getGithub());
    }

    private String replaceExperience(String latex,
                                     ResumeData resumeData) {

        StringBuilder builder = new StringBuilder();

        for (ExperienceDTO exp : resumeData.getExperienceDTO()) {

            builder.append("""
                    \\resumeSubheading
                    {%s}{%s}
                    {%s}{%s}
                    
                    \\resumeItemListStart
                    """
                    .formatted(
                            latexEscape(exp.getCompany()),
                            latexEscape(exp.getStartingMonthYear() + " - " + exp.getEndingMonthYear()),
                            latexEscape(exp.getPosition()),
                            latexEscape(exp.getPlaceOfCompany())
                    ));

//            for (String point : exp.getSkillMatchingTruth()) {
            builder.append("\\resumeItem{")
                    .append(latexEscape(exp.getSkillMatchingTruth()))
                    .append("}\n");
//            }

            builder.append("""
                    \\resumeItemListEnd
                    
                    """);
        }

        return latex.replace("$experience$", builder.toString());
    }

    private String replaceTechnicalSkills(String latex,
                                          ResumeData resumeData) {

        String skills = resumeData.getAllTechnicalSkillOfUser()
                .stream()
                .map(TechnicalSkills::getSkillName)
                .collect(Collectors.joining(", "));

        return latex.replace("$skills$", latexEscape(skills));
    }


    private String replaceEducation(String latex, ResumeData resumeData) {
        StringBuilder builder = new StringBuilder();

        for (Education edu : resumeData.getEducations()) {

            builder.append("""
                    \\resumeSubheading
                    {%s}{%s}
                    {%s}{%s}
                    
                    """.formatted(
                    latexEscape(edu.getNameOfInstitution()),
                    latexEscape(edu.getCompletedMonthYear()),
                    latexEscape(edu.getCourseName()),
                    latexEscape(edu.getPlaceOfInstitution())
            ));
        }

        return latex.replace("$education$", builder.toString());
    }

    private String latexEscape(String text) {
        if (text == null) return "";

        return text
                .replace("\\", "\\textbackslash{}")
                .replace("&", "\\&")
                .replace("%", "\\%")
                .replace("$", "\\$")
                .replace("#", "\\#")
                .replace("_", "\\_")
                .replace("{", "\\{")
                .replace("}", "\\}")
                .replace("~", "\\textasciitilde{}")
                .replace("^", "\\textasciicircum{}");
    }


}
