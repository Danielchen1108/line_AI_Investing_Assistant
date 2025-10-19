package com.example.lineAiInvestingAssistant.controller;

import com.example.lineAiInvestingAssistant.service.youtube.YoutubeAuthorService;
import com.example.lineAiInvestingAssistant.service.youtube.YoutubeProcessingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/youtube")
public class YoutubeManualController {

    private final YoutubeAuthorService authorService;
    private final YoutubeProcessingService processingService;

    public YoutubeManualController(YoutubeAuthorService authorService,
                                   YoutubeProcessingService processingService) {
        this.authorService = authorService;
        this.processingService = processingService;
    }

    @PostMapping("/authors/{channelId}/process")
    public ResponseEntity<ManualProcessingResponse> processByChannelId(@PathVariable String channelId) {
        return authorService.findByChannelId(channelId)
                .map(author -> {
                    try {
                        var results = processingService.processAuthor(author);
                        boolean hasVideos = !results.isEmpty();
                        ManualProcessingResponse response = new ManualProcessingResponse(
                                "OK",
                                channelId,
                                author.getName(),
                                hasVideos,
                                hasVideos ? null : "No videos fetched for channel",
                                results.stream()
                                        .map(result -> new VideoResult(
                                                result.videoId(),
                                                result.title(),
                                                result.publishedAt() != null ? result.publishedAt().toString() : null,
                                                result.audioDownloaded(),
                                                result.audioPath(),
                                                result.transcript(),
                                                result.transcriptFile(),
                                                result.analysisFile(),
                                                result.analysisText()
                                        ))
                                        .toList()
                        );
                        return ResponseEntity.ok(response);
                    } catch (Exception ex) {
                        log.error("Manual processing failed for channel {}", channelId, ex);
                        ManualProcessingResponse response = new ManualProcessingResponse(
                                "ERROR",
                                channelId,
                                author.getName(),
                                false,
                                ex.getMessage(),
                                null
                        );
                        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
                    }
                })
                .orElseGet(() -> {
                    ManualProcessingResponse response = new ManualProcessingResponse(
                            "NOT_FOUND",
                            channelId,
                            null,
                            false,
                            "Channel not registered",
                            null
                    );
                    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
                });
    }

    public record ManualProcessingResponse(
            String status,
            String channelId,
            String authorName,
            boolean processed,
            String message,
            java.util.List<VideoResult> videos
    ) {
    }

    public record VideoResult(
            String videoId,
            String title,
            String publishedAt,
            boolean audioDownloaded,
            String audioPath,
            String transcript,
            String transcriptFile,
            String analysisFile,
            String analysisText
    ) {
    }
}
