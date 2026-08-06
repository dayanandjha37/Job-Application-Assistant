package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.DTO.ResumeData;
import org.djsoftwares.resumetransformer.entity.Education;
import org.djsoftwares.resumetransformer.entity.Project;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.djsoftwares.resumetransformer.enums.SkillType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Service
public class LatexGeneratorService {

    private ResumeDataAssemblerService resumeDataAssemblerService;

    public LatexGeneratorService(ResumeDataAssemblerService resumeDataAssemblerService) {
        this.resumeDataAssemblerService = resumeDataAssemblerService;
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
        latex = replaceProjects(latex, resumeData);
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
                .replace("$linkedin$", normalizeUrl(resumeData.getUserDetails().getLinkedin()))
                .replace("$github$", normalizeUrl(resumeData.getUserDetails().getGithub()))
                .replace("$location$", resumeData.getUserDetails().getPlaceOfLiving());
    }

    /**
     * Normalizes a URL before it is injected into the LaTeX template.
     * <p>
     * 1. Trims surrounding whitespace. A trailing space in a stored value
     * (e.g. "https://.../dayanandjha37 ") would otherwise be URL-encoded
     * by hyperref as "%20" and land on a 404.
     * 2. Ensures an http(s) scheme is present. Without it (e.g. a bare
     * "github.com/...") hyperref cannot create a clickable external link,
     * so the link does nothing when clicked.
     */
    private String normalizeUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String url = raw.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        return url;
    }

    private String replaceExperience(String latex,
                                     ResumeData resumeData) {

        StringBuilder builder = new StringBuilder();

        for (ExperienceDTO exp : resumeData.getExperienceDTO()) {

            builder.append("""
                    \\resumeSubheading
                    {%s}{%s}
                    {%s}{%s}
                    
                    """
                    .formatted(
                            latexEscape(exp.getCompany()),
                            latexEscape(exp.getStartingMonthYear() + " - " + exp.getEndingMonthYear()),
                            latexEscape(exp.getPosition()),
                            latexEscape(exp.getPlaceOfCompany())
                    ));

            List<String> bullets = splitBullets(exp.getSkillMatchingTruth());
            if (!bullets.isEmpty()) {
                builder.append("\\resumeItemListStart\n");
                for (String point : bullets) {
                    builder.append("\\resumeItem{")
                            .append(latexEscape(point))
                            .append("}\n");
                }
                builder.append("\\resumeItemListEnd\n\n");
            }
        }

        if (builder.isEmpty()) {
            return latex.replace("$experience$", "");
        }

        String section = "\\section{Experience}\n"
                + "\\resumeSubHeadingListStart\n"
                + builder
                + "\\resumeSubHeadingListEnd\n";

        return latex.replace("$experience$", section);
    }

    private String replaceTechnicalSkills(String latex,
                                          ResumeData resumeData) {

        List<TechnicalSkills> allSkills = resumeData.getAllTechnicalSkillOfUser();
        if (allSkills == null || allSkills.isEmpty()) {
            return latex.replace("$skills$", "");
        }

        // Group skills by their skillType, preserving encounter order.
        Map<SkillType, List<String>> skillsByType = new LinkedHashMap<>();
        for (TechnicalSkills skill : allSkills) {
            if (skill.getSkillType() == null || skill.getSkillName() == null
                    || skill.getSkillName().isBlank()) {
                continue;
            }
            skillsByType
                    .computeIfAbsent(skill.getSkillType(), k -> new ArrayList<>())
                    .add(skill.getSkillName());
        }

        if (skillsByType.isEmpty()) {
            return latex.replace("$skills$", "");
        }

        // Build one line per skillType: e.g. "Languages: Java, JavaScript, SQL".
        String skillsLines = skillsByType.entrySet().stream()
                .map(e -> {
                    String label = latexEscape(e.getKey().name().replace('_', ' '));
                    String values = latexEscape(String.join(", ", e.getValue()));
                    return "\t\t\\textbf{" + label + ":} " + values;
                })
                .collect(Collectors.joining(" \\\\\n"));

        String section = "\\section{Technical Skills}\n"
                + "    \\begin{itemize}[leftmargin=0.15in, label={}]\n"
                + "\t\\small{\\item{\n"
                + skillsLines + "\n"
                + "\t}}\n"
                + "    \\end{itemize}\n";

        return latex.replace("$skills$", section);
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

        if (builder.isEmpty()) {
            return latex.replace("$education$", "");
        }

        String section = "\\section{Education}\n"
                + "    \\resumeSubHeadingListStart\n"
                + builder
                + "    \\resumeSubHeadingListEnd\n";

        return latex.replace("$education$", section);
    }

    /**
     * Splits the LLM's multi-line experience output into individual bullet
     * points. Strips leading bullet markers (-, *, •) and "1." style numbering
     * the model may emit, and drops empty lines.
     */
    private List<String> splitBullets(String skillMatchingTruth) {
        if (skillMatchingTruth == null || skillMatchingTruth.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(skillMatchingTruth.split("\\r?\\n"))
                .map(String::trim)
                .map(line -> line.replaceAll("^[\\-\\*•\\u2022]\\s*", ""))
                .map(line -> line.replaceAll("^\\d+[\\.\\)]\\s*", ""))
                .filter(line -> !line.isEmpty())
                .toList();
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

    private String replaceProjects(String latex, ResumeData resumeData) {

        if (resumeData.getProjects() == null || resumeData.getProjects().isEmpty()) {
            return latex.replace("$projects$", "");
        }

        StringBuilder builder = new StringBuilder();

        for (Project project : resumeData.getProjects()) {

            builder.append("""
                    \\resumeProjectHeading
                    {\\textbf{%s} $|$ \\emph{%s}}{}
                    """.formatted(
                    latexEscape(project.getProjectName()),
                    latexEscape(project.getTechnologies())
            ));

            // Split project highlights into individual bullet points
            List<String> bullets = splitBullets(project.getHighlights());

            if (!bullets.isEmpty()) {

                builder.append("\\resumeItemListStart\n");

                for (String point : bullets) {
                    builder.append("\\resumeItem{")
                            .append(latexEscape(point))
                            .append("}\n");
                }

                builder.append("\\resumeItemListEnd\n\n");
            }
        }

        String section = "\\section{Projects}\n"
                + "\\resumeSubHeadingListStart\n\n"
                + builder
                + "\\resumeSubHeadingListEnd\n";

        return latex.replace("$projects$", section);
    }


}
