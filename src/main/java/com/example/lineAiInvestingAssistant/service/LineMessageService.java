package com.example.lineAiInvestingAssistant.service;

public interface LineMessageService {

    LineMessageServiceResponse handleWebhook(String requestBody);

    record LineMessageServiceResponse(String status, boolean replied) {
    }
}
