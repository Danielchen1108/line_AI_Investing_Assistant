package com.example.lineAiInvestingAssistant.service;

import com.example.lineAiInvestingAssistant.entity.LineWebhookEvent;
import com.example.lineAiInvestingAssistant.handler.LineEventHandler;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Optional;

@Slf4j
@Service
public class LineMessageServiceImpl implements LineMessageService {

    private final LineMessageClient lineMessageClient;
    private final LineEventHandler lineEventHandler;

    public LineMessageServiceImpl(LineMessageClient lineMessageClient,
                                  LineEventHandler lineEventHandler) {
        this.lineMessageClient = lineMessageClient;
        this.lineEventHandler = lineEventHandler;
    }

    @Override
    public LineMessageServiceResponse handleWebhook(String requestBody) {
        try {
            LineWebhookEvent event = parseFirstEvent(requestBody);
            if (event == null) {
                return new LineMessageServiceResponse("NO_EVENT", false);
            }

            if (!"text".equalsIgnoreCase(event.getMessageType())) {
                log.info("Ignoring non-text message type: {}", event.getMessageType());
                return new LineMessageServiceResponse("IGNORED", false);
            }

            Optional<String> reply = lineEventHandler.handleTextEvent(event.getUserId(), event.getMessageText());
            if (StringUtils.hasText(event.getReplyToken())) {
                reply.filter(StringUtils::hasText)
                        .ifPresent(text -> lineMessageClient.replyText(event.getReplyToken(), text));
                return new LineMessageServiceResponse("OK", reply.isPresent());
            }

            log.warn("Missing replyToken, cannot send reply: {}", requestBody);
            return new LineMessageServiceResponse("MISSING_REPLY_TOKEN", false);
        } catch (Exception ex) {
            log.error("Error handling LINE webhook", ex);
            return new LineMessageServiceResponse("ERROR", false);
        }
    }

    private LineWebhookEvent parseFirstEvent(String requestBody) {
        JSONObject payload = new JSONObject(requestBody);
        JSONArray events = payload.optJSONArray("events");
        if (events == null || events.isEmpty()) {
            log.warn("Received webhook without events: {}", requestBody);
            return null;
        }

        JSONObject event = events.getJSONObject(0);
        String replyToken = event.optString("replyToken");
        String messageType = event.optJSONObject("message") != null
                ? event.getJSONObject("message").optString("type")
                : "";
        String messageText = event.optJSONObject("message") != null
                ? event.getJSONObject("message").optString("text")
                : "";
        String userId = event.optJSONObject("source") != null
                ? event.getJSONObject("source").optString("userId")
                : "";

        return new LineWebhookEvent(replyToken, userId, messageType, messageText);
    }
}
