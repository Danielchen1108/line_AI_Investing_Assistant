package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
public class YoutubeSyncScheduler {

    private final YoutubeAuthorService authorService;
    private final YoutubeProcessingService processingService;
    private final boolean fetchEnabled;

    public YoutubeSyncScheduler(YoutubeAuthorService authorService,
                                YoutubeProcessingService processingService,
                                @Value("${youtube.fetch.enabled:true}") boolean fetchEnabled) {
        this.authorService = authorService;
        this.processingService = processingService;
        this.fetchEnabled = fetchEnabled;
    }

    @Scheduled(cron = "${youtube.fetch.cron:0 0 7 * * *}")
    public void syncAuthors() {
        if (!fetchEnabled) {
            log.debug("YouTube fetch disabled, skipping scheduled job");
            return;
        }

        List<YoutubeAuthor> authors = authorService.findActiveAuthors();
        LocalDateTime now = LocalDateTime.now();
        for (YoutubeAuthor author : authors) {
            var results = processingService.processAuthor(author);
            results.stream()
                    .filter(result -> !result.audioDownloaded())
                    .findAny()
                    .ifPresent(result -> log.warn("Audio not downloaded for video {} of channel {}", result.videoId(), author.getChannelId()));
            authorService.markFetched(author, now);
        }
    }
}
