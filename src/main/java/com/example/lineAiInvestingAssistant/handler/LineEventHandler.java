package com.example.lineAiInvestingAssistant.handler;

import java.util.Optional;

/**
 * 定義 LINE 文本事件的處理介面。
 */
public interface LineEventHandler {

    Optional<String> handleTextEvent(String userId, String messageText);
}
