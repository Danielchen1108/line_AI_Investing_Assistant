package com.example.lineAiInvestingAssistant.service.youtube;

import org.json.JSONArray;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;

@Service
public class NlpAnalyzerService {

    public AnalysisResult analyze(String cleanText) {
        if (!StringUtils.hasText(cleanText)) {
            return new AnalysisResult(null, "neutral", null, "[]");
        }

        String summary = cleanText.length() > 200
                ? cleanText.substring(0, 200) + "..."
                : cleanText;

        String sentiment = detectSentiment(cleanText);
        String eventType = detectEventType(cleanText);
        String stocks = toStocksJson(extractStocks(cleanText));

        return new AnalysisResult(summary, sentiment, eventType, stocks);
    }

    private String detectSentiment(String text) {
        String lower = text.toLowerCase();
        if (lower.contains("buy") || lower.contains("看好")) {
            return "bullish";
        }
        if (lower.contains("sell") || lower.contains("看壞")) {
            return "bearish";
        }
        return "neutral";
    }

    private String detectEventType(String text) {
        String lower = text.toLowerCase();
        if (lower.contains("earnings") || lower.contains("法說")) {
            return "earnings";
        }
        if (lower.contains("product") || lower.contains("新品")) {
            return "product_launch";
        }
        return "general";
    }

    private List<String> extractStocks(String text) {
        return Collections.emptyList();
    }

    private String toStocksJson(List<String> stocks) {
        return new JSONArray(stocks).toString();
    }

    public record AnalysisResult(String summary, String sentiment, String eventType, String stocksJson) {
    }
}
