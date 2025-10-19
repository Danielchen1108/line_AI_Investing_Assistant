package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.annotation.PostConstruct;
import java.util.Arrays;

@Slf4j
@Component
public class YoutubeAuthorBootstrap {

    private final YoutubeAuthorService authorService;
    private final String bootstrapConfig;

    public YoutubeAuthorBootstrap(YoutubeAuthorService authorService,
                                  @Value("${youtube.bootstrap.authors:}") String bootstrapConfig) {
        this.authorService = authorService;
        this.bootstrapConfig = bootstrapConfig;
    }

    @PostConstruct
    public void ensureAuthors() {
        if (!StringUtils.hasText(bootstrapConfig)) {
            return;
        }

        Arrays.stream(bootstrapConfig.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .forEach(this::ensureAuthorExists);
    }

    private void ensureAuthorExists(String entry) {
        String[] parts = entry.split(":", 2);
        if (parts.length != 2) {
            log.warn("Invalid youtube.bootstrap.authors entry: {}", entry);
            return;
        }
        String name = parts[0].trim();
        String channelId = parts[1].trim();
        if (!StringUtils.hasText(channelId)) {
            log.warn("Missing channelId in youtube.bootstrap.authors entry: {}", entry);
            return;
        }

        authorService.findByChannelId(channelId).ifPresentOrElse(
                existing -> log.debug("YouTube author {} already registered", existing.getChannelId()),
                () -> {
                    YoutubeAuthor author = new YoutubeAuthor();
                    author.setName(StringUtils.hasText(name) ? name : channelId);
                    author.setChannelId(channelId);
                    authorService.save(author);
                    log.info("Bootstrap YouTube author {} ({})", author.getName(), channelId);
                }
        );
    }
}
