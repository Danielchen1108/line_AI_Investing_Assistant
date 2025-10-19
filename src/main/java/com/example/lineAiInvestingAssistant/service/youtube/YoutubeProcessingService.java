package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.ChannelAnalysis;
import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeVideo;
import com.example.lineAiInvestingAssistant.repository.youtube.ChannelAnalysisRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class YoutubeProcessingService {

    private final YoutubeFetcherService fetcherService;
    private final TextCleanerService textCleanerService;
    private final NlpAnalyzerService nlpAnalyzerService;
    private final YoutubeVideoService videoService;
    private final YoutubeAudioDownloadService audioDownloadService;
    private final GeminiTranscriptionService transcriptionService;
    private final GeminiSummaryService highlightService;
    private final AudioSegmentationService segmentationService;
    private final ChannelAnalysisRepository channelAnalysisRepository;
    private final Path transcriptOutputDir;

    public YoutubeProcessingService(YoutubeFetcherService fetcherService,
                                    TextCleanerService textCleanerService,
                                    NlpAnalyzerService nlpAnalyzerService,
                                    YoutubeVideoService videoService,
                                    YoutubeAudioDownloadService audioDownloadService,
                                    GeminiTranscriptionService transcriptionService,
                                    GeminiSummaryService highlightService,
                                    AudioSegmentationService segmentationService,
                                    ChannelAnalysisRepository channelAnalysisRepository,
                                    @Value("${transcription.output.dir:D:/SideProject/analyizeTxt}") String transcriptOutputDir) {
        this.fetcherService = fetcherService;
        this.textCleanerService = textCleanerService;
        this.nlpAnalyzerService = nlpAnalyzerService;
        this.videoService = videoService;
        this.audioDownloadService = audioDownloadService;
        this.transcriptionService = transcriptionService;
        this.highlightService = highlightService;
        this.segmentationService = segmentationService;
        this.channelAnalysisRepository = channelAnalysisRepository;
        this.transcriptOutputDir = Paths.get(transcriptOutputDir).toAbsolutePath().normalize();
    }

    public List<VideoProcessingResult> processAuthor(YoutubeAuthor author) {
        log.info("Start processing channel {}", author.getChannelId());
        return fetcherService.fetchRecentVideos(author)
                .stream()
                .map(payload -> handleVideo(author, payload))
                .toList();
    }

    private VideoProcessingResult handleVideo(YoutubeAuthor author, YoutubeFetcherService.YoutubeVideoPayload payload) {
        YoutubeVideo video = new YoutubeVideo();
        video.setAuthor(author);
        video.setVideoId(payload.videoId());
        video.setTitle(payload.title());

        LocalDateTime publishedAt = payload.publishedAt() != null
                ? payload.publishedAt().toLocalDateTime()
                : null;
        video.setPublishedAt(publishedAt);

        String audioPath = audioDownloadService.downloadAudio(author, payload)
                .map(Path::toString)
                .map(path -> {
                    video.setAudioPath(path);
                    return path;
                })
                .orElse(null);

        TranscriptResult transcriptResult = buildTranscript(payload, audioPath);
        String transcript = transcriptResult != null ? transcriptResult.text() : null;
        video.setTranscript(transcript);

        String cleanText = textCleanerService.clean(transcript);
        video.setCleanText(cleanText);

        var nlpResult = nlpAnalyzerService.analyze(cleanText);
        video.setSummary(null);
        video.setSentiment(nlpResult.sentiment());
        video.setEventType(nlpResult.eventType());
        video.setStocks(nlpResult.stocksJson());

        SummaryResult highlightResult = buildHighlights(payload.title(), transcript);
        if (highlightResult != null && StringUtils.hasText(highlightResult.text())) {
            log.info("Market highlights for {} - {}:{}{}", payload.videoId(), payload.title(),
                    System.lineSeparator(), highlightResult.text());
        }
        saveAnalysisRecord(author, transcriptResult, highlightResult);

        videoService.saveOrUpdate(video);
        return new VideoProcessingResult(
                payload.videoId(),
                payload.title(),
                payload.publishedAt(),
                audioPath != null,
                audioPath,
                transcript,
                transcriptResult != null ? transcriptResult.fileName() : null,
                highlightResult != null ? highlightResult.fileName() : null,
                highlightResult != null ? highlightResult.text() : null
        );
    }

    private TranscriptResult buildTranscript(YoutubeFetcherService.YoutubeVideoPayload payload, String audioPath) {
        if (!StringUtils.hasText(audioPath)) {
            log.warn("Skip transcription because audio download failed for video {}", payload.videoId());
            return null;
        }

        AudioSegmentationService.SegmentationResult segmentation = segmentationService.segment(Path.of(audioPath));
        List<Path> segments = segmentation.segments();
        List<Path> failedSegments = new ArrayList<>();
        StringBuilder transcriptBuilder = new StringBuilder();

        try {
            for (Path segment : segments) {
                transcriptionService.transcribeFile(segment.toString())
                        .filter(StringUtils::hasText)
                        .ifPresentOrElse(text -> {
                            String cleaned = sanitizeSegmentText(text);
                            if (!StringUtils.hasText(cleaned)) {
                                failedSegments.add(segment);
                                return;
                            }
                            if (transcriptBuilder.length() > 0) {
                                transcriptBuilder.append(System.lineSeparator()).append(System.lineSeparator());
                            }
                            transcriptBuilder.append(cleaned);
                        }, () -> failedSegments.add(segment));
            }
        } finally {
            segmentationService.cleanup(segmentation);
        }

        if (!failedSegments.isEmpty()) {
            log.warn("Transcription failed for {} segments of video {}: {}", failedSegments.size(), payload.videoId(), failedSegments);
        }

        if (transcriptBuilder.isEmpty()) {
            log.warn("Transcript is null for video {} despite audio download success", payload.videoId());
            return null;
        }

        String transcript = transcriptBuilder.toString();
        Path file = persistTranscript(audioPath, transcript);
        return new TranscriptResult(transcript, file != null ? file.getFileName().toString() : null);
    }

    private SummaryResult buildHighlights(String title, String transcript) {
        if (!StringUtils.hasText(transcript)) {
            return null;
        }
        return highlightService.summarize(title, transcript)
                .map(this::sanitizeHighlightText)
                .map(text -> {
                    Path file = persistHighlightFile(title, text);
                    return new SummaryResult(text, file != null ? file.getFileName().toString() : null);
                })
                .orElse(null);
    }

    private String sanitizeSegmentText(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        String sanitized = text.strip();
        sanitized = sanitized.replaceFirst("^好的[，,、]?這是您提供的音檔逐字稿[，,、]?已轉寫為繁體中文，並保留了重要數字與專有名詞[:：]?\\s*", "");
        sanitized = sanitized.replaceFirst("^好的[，,、]?以下為(?:本段)?音訊逐字稿[:：]?\\s*", "");
        sanitized = sanitized.replaceFirst("^以下為(?:您提供的)?音檔逐字稿[:：]?\\s*", "");
        return sanitized.strip();
    }

    private String sanitizeHighlightText(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        String sanitized = text.strip();
        sanitized = sanitized.replaceFirst("^好的[，,、]?這是(?:您提供的)?音檔整理[:：]?\\s*", "");
        sanitized = sanitized.replaceFirst("^以下為(?:音檔|逐字稿)整理[:：]?\\s*", "");
        return sanitized.strip();
    }

    private Path persistTranscript(String audioPath, String transcript) {
        if (!StringUtils.hasText(transcript)) {
            return null;
        }
        try {
            Files.createDirectories(transcriptOutputDir);
            String baseName = stripExtension(Path.of(audioPath).getFileName().toString());
            Path targetFile = transcriptOutputDir.resolve(baseName + ".txt");
            Files.writeString(targetFile, transcript, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            log.info("Persisted transcript to {}", targetFile);
            return targetFile;
        } catch (IOException ex) {
            log.error("Failed to persist transcript for {} to directory {}", audioPath, transcriptOutputDir, ex);
            return null;
        }
    }

    private Path persistHighlightFile(String title, String highlight) {
        if (!StringUtils.hasText(highlight)) {
            return null;
        }
        try {
            Files.createDirectories(transcriptOutputDir);
            String baseName = stripExtension(title);
            Path targetFile = transcriptOutputDir.resolve(baseName + "_analysis.txt");
            Files.writeString(targetFile, highlight, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            log.info("Persisted analysis to {}", targetFile);
            return targetFile;
        } catch (IOException ex) {
            log.error("Failed to persist analysis for {} to directory {}", title, transcriptOutputDir, ex);
            return null;
        }
    }

    private void saveAnalysisRecord(YoutubeAuthor author,
                                    TranscriptResult transcriptResult,
                                    SummaryResult highlightResult) {
        if (channelAnalysisRepository == null) {
            return;
        }
        ChannelAnalysis record = new ChannelAnalysis(
                author.getChannelId(),
                author.getName(),
                transcriptResult != null ? transcriptResult.fileName() : null,
                highlightResult != null ? highlightResult.text() : null
        );
        channelAnalysisRepository.save(record);
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    public record VideoProcessingResult(
            String videoId,
            String title,
            java.time.OffsetDateTime publishedAt,
            boolean audioDownloaded,
            String audioPath,
            String transcript,
            String transcriptFile,
            String analysisFile,
            String analysisText
    ) {
    }

    private record TranscriptResult(String text, String fileName) {
    }

    private record SummaryResult(String text, String fileName) {
    }
}
