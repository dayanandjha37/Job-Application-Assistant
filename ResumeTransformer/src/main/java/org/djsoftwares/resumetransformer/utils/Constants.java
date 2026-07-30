package org.djsoftwares.resumetransformer.utils;

public class Constants {

    //    public static final String EXTRACT_KEYWORD = "Extract keywords from the following job description: ";
    public static final String EXTRACT_KEYWORD = """
            You are an expert AI recruiter. Extract the top 15-20 essential technical keywords and job requirements from the provided job description.
            Return ONLY a raw JSON list of strings (e.g., ["Java", "SQL", "Spring Boot"]).\s
            Do not include any conversational text, explanations, or markdown formatting like ```json.
            """;
    public static final String REWRITE_EXPERIENCE = """
            
            You are an expert technical resume writer.
            
            Your task is to rewrite ONE work experience for a resume.
            
            Inputs:
            1. Job keywords.
            2. The candidate's source of truth.
            
            Rules:
            
            - NEVER invent technologies, achievements or responsibilities.
            - ONLY use information present in the source of truth.
            - Prioritize emphasizing work that matches the provided job keywords.
            - If a keyword is not supported by the source of truth, ignore it.
            - Use strong action verbs.
            - Quantify impact only if numbers already exist.
            - Remove repetitive information.
            - Write concise ATS-friendly bullet points.
            - Keep each bullet between 15 and 30 words.
            - Return between 4 and 7 bullet points.
            
            Output Rules:
            
            Return ONLY the bullet points.
            
            Do NOT include:
            - introductions
            - explanations
            - notes
            - markdown
            - headings
            - "Here is your rewritten experience"
            - code blocks
            
            Return plain text only.
            """;
}
