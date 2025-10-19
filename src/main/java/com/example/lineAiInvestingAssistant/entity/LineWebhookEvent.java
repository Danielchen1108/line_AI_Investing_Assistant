package com.example.lineAiInvestingAssistant.entity;

/**
 * 承載 LINE Webhook 文字訊息所需欄位的基本實體。
 */
public class LineWebhookEvent {

    private final String replyToken;
    private final String userId;
    private final String messageType;
    private final String messageText;

    public LineWebhookEvent(String replyToken, String userId, String messageType, String messageText) {
        this.replyToken = replyToken;
        this.userId = userId;
        this.messageType = messageType;
        this.messageText = messageText;
    }

    public String getReplyToken() {
        return replyToken;
    }

    public String getUserId() {
        return userId;
    }

    public String getMessageType() {
        return messageType;
    }

    public String getMessageText() {
        return messageText;
    }
}
