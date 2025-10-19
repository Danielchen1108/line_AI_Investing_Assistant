package com.example.lineAiInvestingAssistant.service;

import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * 封裝呼叫 LINE Messaging API 請求的工具類別。
 */
@Slf4j
@Component
public class LineMessageClient {

    private static final String REPLY_ENDPOINT = "https://api.line.me/v2/bot/message/reply";

    @Value("${line.channel.access.token}")
    private String channelAccessToken;

    private final RestTemplate restTemplate;

    public LineMessageClient(RestTemplateBuilder restTemplateBuilder) {
        this.restTemplate = restTemplateBuilder.build();
    }

    public void replyText(String replyToken, String text) {
        JSONObject message = new JSONObject()
                .put("type", "text")
                .put("text", text);

        JSONObject body = new JSONObject()
                .put("replyToken", replyToken)
                .put("messages", new JSONArray().put(message));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(channelAccessToken);

        HttpEntity<String> request = new HttpEntity<>(body.toString(), headers);
        try {
            restTemplate.postForEntity(REPLY_ENDPOINT, request, String.class);
        } catch (RestClientException ex) {
            log.error("Failed to call LINE reply API: {}", ex.getMessage(), ex);
        }
    }
}
