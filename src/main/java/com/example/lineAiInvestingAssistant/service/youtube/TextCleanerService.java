package com.example.lineAiInvestingAssistant.service.youtube;

import org.springframework.stereotype.Service;

@Service
public class TextCleanerService {

    public String clean(String rawText) {
        if (rawText == null) {
            return null;
        }
        return rawText
                .replaceAll("\\s+", " ")
                .trim();
    }
}
