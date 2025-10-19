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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 使用 Google AI Studio (Gemini) 將音檔轉成文字。
 * 需要在 application.properties 設定 google.ai.api.key 與 google.ai.model。
 */
@Slf4j
@Service
public class GeminiTranscriptionService {

    private static final String API_ENDPOINT_TEMPLATE = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";

    private final RestTemplate restTemplate;
    private final String apiKey;
    private final String model;
    private final String instructions;

    public GeminiTranscriptionService(RestTemplateBuilder restTemplateBuilder,
                                      @Value("${google.ai.api.key:}") String apiKey,
                                      @Value("${google.ai.model:gemini-2.5-flash}") String model,
                                      @Value("${google.ai.transcribe.prompt:請將提供的音檔逐字轉成繁體中文，不要摘要。}") String instructions) {
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofSeconds(30))
                .setReadTimeout(Duration.ofMinutes(2))
                .build();
        this.apiKey = resolveApiKey(apiKey);
        this.model = model;
        this.instructions = instructions;
        log.info("Initialized GeminiTranscriptionService with model '{}' and API key present? {}", model,
                StringUtils.hasText(this.apiKey));
    }

    public Optional<String> transcribeFile(String audioPath) {
        if (!StringUtils.hasText(audioPath)) {
            return Optional.empty();
        }
        return transcribeFile(Path.of(audioPath));
    }

    public Optional<String> transcribeFile(Path audioPath) {
        if (!StringUtils.hasText(apiKey)) {
            log.debug("Gemini API key is empty, skip transcription for {}", audioPath);
            return Optional.empty();
        }

        if (audioPath == null || !Files.exists(audioPath)) {
            log.warn("Audio file {} does not exist, cannot transcribe", audioPath);
            return Optional.empty();
        }

        try {
            byte[] data = Files.readAllBytes(audioPath);
            String base64 = Base64.getEncoder().encodeToString(data);
            log.info("Preparing to transcribe {} (size={} bytes) using model {}", audioPath, data.length, model);
            JSONObject requestBody = buildRequestBody(base64, audioPath);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<String> entity = new HttpEntity<>(requestBody.toString(), headers);
            String url = String.format(API_ENDPOINT_TEMPLATE, model, apiKey);
            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.error("Gemini transcription failed for {} with status {} and body {}", audioPath, response.getStatusCode(), response.getBody());
                return Optional.empty();
            }
            return extractText(response.getBody());
        } catch (org.springframework.web.client.HttpStatusCodeException ex) {
            log.error("Gemini transcription HTTP error for {} status {} body {}", audioPath, ex.getStatusCode(), ex.getResponseBodyAsString(), ex);
            return Optional.empty();
        } catch (IOException ex) {
            log.error("Unable to read audio file {}", audioPath, ex);
            return Optional.empty();
        } catch (Exception ex) {
            log.error("Gemini transcription error for {}: {}", audioPath, ex.getMessage(), ex);
            return Optional.empty();
        }
    }

    private JSONObject buildRequestBody(String base64Audio, Path audioPath) {
        String mimeType = determineMimeType(audioPath);
        JSONObject inlineData = new JSONObject()
                .put("mime_type", mimeType)
                .put("data", base64Audio);

        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", instructions))
                .put(new JSONObject().put("inline_data", inlineData));

        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", parts);

        return new JSONObject()
                .put("contents", new JSONArray().put(content));
    }

    private Optional<String> extractText(String responseBody) {
        JSONObject payload;
        try {
            payload = new JSONObject(responseBody);
        } catch (Exception ex) {
            log.error("Gemini response is not valid JSON: {}", responseBody, ex);
            return Optional.empty();
        }
        JSONArray candidates = payload.optJSONArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            log.warn("Gemini response missing candidates: {}", responseBody);
            return Optional.empty();
        }

        JSONObject firstCandidate = candidates.getJSONObject(0);
        JSONObject content = firstCandidate.optJSONObject("content");
        if (content == null) {
            log.warn("Gemini response missing content: {}", responseBody);
            return Optional.empty();
        }

        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) {
            log.warn("Gemini content missing parts: {}", responseBody);
            return Optional.empty();
        }

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            String text = parts.getJSONObject(i).optString("text");
            if (StringUtils.hasText(text)) {
                builder.append(text);
            }
        }

        String result = builder.toString().trim();
        if (!StringUtils.hasText(result)) {
            log.warn("Gemini returned empty transcript: {}", responseBody);
            return Optional.empty();
        }
        return Optional.of(result);
    }

    private String determineMimeType(Path audioPath) {
        String name = audioPath.getFileName().toString().toLowerCase();
        if (name.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (name.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (name.endsWith(".wav")) {
            return "audio/wav";
        }
        if (name.endsWith(".ogg")) {
            return "audio/ogg";
        }
        return "audio/mpeg";
    }

    private String resolveApiKey(String providedValue) {
        if (StringUtils.hasText(providedValue)) {
            return providedValue;
        }
        String envValue = System.getenv("GOOGLE_AI_API_KEY");
        if (StringUtils.hasText(envValue)) {
            log.debug("Resolved Gemini API key from environment variable");
            return envValue;
        }
        Optional<String> fromFile = readKeyFromDotEnv();
        fromFile.ifPresent(value -> log.debug("Resolved Gemini API key from .env file"));
        return fromFile.orElse("");
    }

    private Optional<String> readKeyFromDotEnv() {
        Path dotenvPath = Path.of(".env");
        if (!Files.exists(dotenvPath)) {
            return Optional.empty();
        }
        try (Stream<String> lines = Files.lines(dotenvPath)) {
            Map<String, String> values = lines
                    .map(String::trim)
                    .filter(line -> StringUtils.hasText(line) && !line.startsWith("#"))
                    .map(line -> line.split("=", 2))
                    .filter(parts -> parts.length == 2)
                    .collect(Collectors.toMap(parts -> parts[0].trim(), parts -> parts[1].trim(), (a, b) -> b));
            return Optional.ofNullable(values.get("GOOGLE_AI_API_KEY"));
        } catch (IOException ex) {
            log.warn("Failed to read GOOGLE_AI_API_KEY from .env file", ex);
            return Optional.empty();
        }
    }
}
