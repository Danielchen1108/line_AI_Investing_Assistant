package com.example.lineAiInvestingAssistant.controller;

import com.example.lineAiInvestingAssistant.service.LineMessageService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/webhook")
public class LineWebhookController {

    private final LineMessageService lineMessageService;

    public LineWebhookController(LineMessageService lineMessageService) {
        this.lineMessageService = lineMessageService;
    }

    @PostMapping
    public ResponseEntity<String> handleWebhook(@RequestBody String body) {
        LineMessageService.LineMessageServiceResponse response = lineMessageService.handleWebhook(body);
        return ResponseEntity.ok(response.status());
    }
}
