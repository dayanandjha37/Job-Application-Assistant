package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.utils.Constants;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class KeywordExtractorService {

    private ChatClient ollamaChatClient;

    public KeywordExtractorService(ChatClient.Builder chatClientBuilder) {
        this.ollamaChatClient = chatClientBuilder.build();
    }

    public List<String> extractKeywords(String jobDescription) {

        List<String> keywords = ollamaChatClient.prompt()
                .system(Constants.EXTRACT_KEYWORD) // Instruction
                .user(jobDescription)             // Input Data
                .call()
                .entity(new ParameterizedTypeReference<List<String>>() {
                });
        return keywords;

    }
}
