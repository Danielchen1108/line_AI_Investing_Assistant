package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 透過外部指令 (預設 yt-dlp) 下載 YouTube 影片音訊。
 * 指令需要預先安裝於主機，否則會記錄錯誤並略過。
 */
@Slf4j
@Service
public class YoutubeAudioDownloadService {

    private static final String YOUTUBE_URL_PREFIX = "https://www.youtube.com/watch?v=";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final String GOOAYE_CHANNEL_ID = "UC23rnlQU_qE3cec9x709peA";
    private static final String GOOAYE_FILENAME_PREFIX = "Gooaye";

    private final boolean downloadEnabled;
    private final Path downloadDirectory;
    private final String downloadCommand;
    private final String audioFormat;
    private final boolean overwriteExisting;

    public YoutubeAudioDownloadService(
            @Value("${youtube.download.enabled:true}") boolean downloadEnabled,
            @Value("${youtube.download.base-dir:downloads/audio}") String downloadDir,
            @Value("${youtube.download.command:yt-dlp}") String downloadCommand,
            @Value("${youtube.download.audio-format:mp3}") String audioFormat,
            @Value("${youtube.download.overwrite:false}") boolean overwriteExisting) {
        this.downloadEnabled = downloadEnabled;
        this.downloadDirectory = Paths.get(downloadDir).toAbsolutePath().normalize();
        this.downloadCommand = downloadCommand;
        this.audioFormat = audioFormat;
        this.overwriteExisting = overwriteExisting;
    }

    public Optional<Path> downloadAudio(YoutubeAuthor author, YoutubeFetcherService.YoutubeVideoPayload payload) {
        if (!downloadEnabled) {
            log.debug("YouTube audio download disabled, skipping {}", payload.videoId());
            return Optional.empty();
        }

        if (author == null || !StringUtils.hasText(author.getName())) {
            log.warn("Missing author info for video {}, cannot derive file name", payload.videoId());
            return Optional.empty();
        }

        if (!StringUtils.hasText(payload.videoId())) {
            log.warn("Missing videoId, cannot download audio");
            return Optional.empty();
        }

        try {
            Files.createDirectories(downloadDirectory);
        } catch (IOException ex) {
            log.error("Failed to create download directory {}: {}", downloadDirectory, ex.getMessage(), ex);
            return Optional.empty();
        }

        String safeAuthorName = sanitize(author.getName());
        String datePart = resolveDatePart(payload.publishedAt());
        String fileName = resolveFileName(author, safeAuthorName, datePart);
        Path targetFile = downloadDirectory.resolve(fileName);

        if (Files.exists(targetFile) && !overwriteExisting) {
            log.debug("Audio file {} already exists, skip downloading", targetFile);
            return Optional.of(targetFile);
        }

        List<String> command = buildCommand(targetFile, payload.videoId());

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            captureProcessOutput(process);
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                log.error("Audio download failed for video {} with exit code {}", payload.videoId(), exitCode);
                deleteIfExists(targetFile);
                return Optional.empty();
            }
            if (!Files.exists(targetFile)) {
                log.error("Audio download command completed but file not found: {}", targetFile);
                return Optional.empty();
            }
            return Optional.of(targetFile);
        } catch (IOException ex) {
            log.error("Failed to start download command '{}': {}", downloadCommand, ex.getMessage(), ex);
            deleteIfExists(targetFile);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Audio download interrupted for video {}", payload.videoId(), ex);
            deleteIfExists(targetFile);
        }
        return Optional.empty();
    }

    private void captureProcessOutput(Process process) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.debug("[yt-dlp] {}", line);
            }
        }
    }

    private List<String> buildCommand(Path targetFile, String videoId) {
        List<String> command = new ArrayList<>();
        command.add(downloadCommand);
        command.add("--extract-audio");
        command.add("--audio-format");
        command.add(audioFormat);
        command.add("--no-playlist");
        command.add("--output");
        command.add(targetFile.toString());
        command.add(YOUTUBE_URL_PREFIX + videoId);
        return command;
    }

    private String resolveDatePart(OffsetDateTime publishedAt) {
        LocalDate date = publishedAt != null
                ? publishedAt.toLocalDate()
                : LocalDate.now();
        return DATE_FORMAT.format(date);
    }

    private String resolveFileName(YoutubeAuthor author, String sanitizedAuthorName, String datePart) {
        String prefix = GOOAYE_CHANNEL_ID.equalsIgnoreCase(author.getChannelId())
                ? GOOAYE_FILENAME_PREFIX
                : sanitizedAuthorName;
        return prefix + "-" + datePart + "." + audioFormat;
    }

    private String sanitize(String value) {
        if (!StringUtils.hasText(value)) {
            return "youtube";
        }
        return value.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void deleteIfExists(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            log.warn("Failed to delete incomplete file {}: {}", file, ex.getMessage());
        }
    }
}
