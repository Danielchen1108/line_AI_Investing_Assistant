package com.example.lineAiInvestingAssistant.handler;

import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 範例事件處理器，將收到的文字訊息直接回覆。
 */
@Component
public class EchoLineEventHandler implements LineEventHandler {

    private static final String EMPTY_MESSAGE_HINT = "Please send a text message so the bot can respond.";

    @Override
    public Optional<String> handleTextEvent(String userId, String messageText) {
        if (messageText == null || messageText.trim().isEmpty()) {
            return Optional.of(EMPTY_MESSAGE_HINT);
        }
        return Optional.of("Echo: " + messageText);
    }
}
