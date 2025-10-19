package com.example.lineAiInvestingAssistant.service.youtube;

import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Optional;

/**
 * 使用 Gemini 將逐字稿整理成市場分析報告。
 */
@Slf4j
@Service
public class GeminiSummaryService {

    private static final String API_ENDPOINT_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";

    private final RestTemplate restTemplate;
    private final String apiKey;
    private final String model;
    private final String analysisPromptTemplate;

    public GeminiSummaryService(RestTemplateBuilder restTemplateBuilder,
                                @Value("${google.ai.api.key:}") String apiKey,
                                @Value("${google.ai.model:gemini-2.5-flash}") String model,
                                @Value("${google.ai.analysis.prompt:}") String analysisPromptTemplate) {
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofSeconds(30))
                .setReadTimeout(Duration.ofMinutes(2))
                .build();
        this.apiKey = resolveApiKey(apiKey);
        this.model = model;
        this.analysisPromptTemplate = analysisPromptTemplate;
    }

    public Optional<String> summarize(String title, String transcript) {
        if (!StringUtils.hasText(apiKey)) {
            log.debug("Gemini API key empty, skip summary for {}", title);
            return Optional.empty();
        }
        if (!StringUtils.hasText(transcript)) {
            return Optional.empty();
        }

        try {
            JSONObject requestBody = buildRequestBody(transcript);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            String url = String.format(API_ENDPOINT_TEMPLATE, model, apiKey);
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url, new HttpEntity<>(requestBody.toString(), headers), String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.error("Gemini analysis failed with status {} and body {}", response.getStatusCode(), response.getBody());
                return Optional.empty();
            }
            return extractText(response.getBody());
        } catch (Exception ex) {
            log.error("Gemini analysis error for {}: {}", title, ex.getMessage(), ex);
            return Optional.empty();
        }
    }

    private JSONObject buildRequestBody(String transcript) {
        String prompt = StringUtils.hasText(analysisPromptTemplate)
                ? String.format(analysisPromptTemplate, transcript)
                : transcript;

        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", prompt));

        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", parts);

        return new JSONObject()
                .put("contents", new JSONArray().put(content));
    }

    private Optional<String> extractText(String responseBody) {
        JSONObject payload = new JSONObject(responseBody);
        JSONArray candidates = payload.optJSONArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            log.warn("Gemini analysis response missing candidates: {}", responseBody);
            return Optional.empty();
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        if (content == null) {
            log.warn("Gemini analysis response missing content: {}", responseBody);
            return Optional.empty();
        }
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) {
            log.warn("Gemini analysis content missing parts: {}", responseBody);
            return Optional.empty();
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            String text = parts.getJSONObject(i).optString("text");
            if (StringUtils.hasText(text)) {
                if (builder.length() > 0) {
                    builder.append(System.lineSeparator()).append(System.lineSeparator());
                }
                builder.append(text.trim());
            }
        }
        return builder.length() > 0 ? Optional.of(builder.toString()) : Optional.empty();
    }

    private String resolveApiKey(String providedValue) {
        if (StringUtils.hasText(providedValue)) {
            return providedValue;
        }
        String envValue = System.getenv("GOOGLE_AI_API_KEY");
        if (StringUtils.hasText(envValue)) {
            log.debug("Resolved Gemini analysis API key from environment variable");
            return envValue;
        }
        return "";
    }
}
