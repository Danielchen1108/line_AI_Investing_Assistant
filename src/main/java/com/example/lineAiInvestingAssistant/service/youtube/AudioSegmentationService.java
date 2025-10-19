package com.example.lineAiInvestingAssistant.service.youtube;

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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 使用 ffmpeg 將過大的音檔切割成多個片段，以符合轉錄服務的限制。
 */
@Slf4j
@Service
public class AudioSegmentationService {

    private final long maxFileSizeBytes;
    private final int segmentDurationSeconds;
    private final String ffmpegCommand;
    private final String targetBitrate;
    private final int sampleRate;

    public AudioSegmentationService(
            @Value("${transcription.segment.max-bytes:15728640}") long maxFileSizeBytes,
            @Value("${transcription.segment.duration-seconds:600}") int segmentDurationSeconds,
            @Value("${transcription.ffmpeg.command:ffmpeg}") String ffmpegCommand,
            @Value("${transcription.segment.bitrate:64000}") String targetBitrate,
            @Value("${transcription.segment.sample-rate:16000}") int sampleRate) {
        this.maxFileSizeBytes = Math.max(1, maxFileSizeBytes);
        this.segmentDurationSeconds = Math.max(30, segmentDurationSeconds);
        this.ffmpegCommand = StringUtils.hasText(ffmpegCommand) ? ffmpegCommand : "ffmpeg";
        this.targetBitrate = StringUtils.hasText(targetBitrate) ? targetBitrate : "64000";
        this.sampleRate = Math.max(8000, sampleRate);
    }

    public SegmentationResult segment(Path audioPath) {
        if (audioPath == null || !Files.exists(audioPath)) {
            log.warn("Audio file {} missing, skip segmentation", audioPath);
            return new SegmentationResult(List.of(), null);
        }

        try {
            long size = Files.size(audioPath);
            if (size <= maxFileSizeBytes) {
                log.debug("Audio file {} size {} bytes within limit {}, skip segmentation", audioPath, size, maxFileSizeBytes);
                return new SegmentationResult(List.of(audioPath), null);
            }
        } catch (IOException ex) {
            log.warn("Failed to read size for {}, skip segmentation", audioPath, ex);
            return new SegmentationResult(List.of(audioPath), null);
        }

        Path tempDir;
        try {
            tempDir = Files.createTempDirectory(audioPath.getParent(), "segments-");
        } catch (IOException ex) {
            log.error("Unable to create temp directory for segmentation of {}", audioPath, ex);
            return new SegmentationResult(List.of(audioPath), null);
        }

        String baseName = stripExtension(audioPath.getFileName().toString());
        Path patternPath = tempDir.resolve(baseName + "_part_%03d.mp3");

        List<String> command = new ArrayList<>();
        command.add(ffmpegCommand);
        command.add("-y");
        command.add("-i");
        command.add(audioPath.toString());
        command.add("-vn");
        command.add("-ar");
        command.add(String.valueOf(sampleRate));
        command.add("-ac");
        command.add("1");
        command.add("-b:a");
        command.add(targetBitrate);
        command.add("-f");
        command.add("segment");
        command.add("-segment_time");
        command.add(String.valueOf(segmentDurationSeconds));
        command.add(patternPath.toString());

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);

        try {
            Process process = builder.start();
            captureLogs(process);
            int exitCode = waitFor(process, Duration.ofMinutes(5));
            if (exitCode != 0) {
                log.error("ffmpeg segmentation exited with code {} for {}", exitCode, audioPath);
                cleanupDirectory(tempDir);
                return new SegmentationResult(List.of(audioPath), null);
            }

            try (Stream<Path> stream = Files.list(tempDir)) {
                List<Path> segments = stream
                        .filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(Path::getFileName))
                        .collect(Collectors.toList());
                if (segments.isEmpty()) {
                    log.warn("ffmpeg segmentation produced no segments for {}", audioPath);
                    cleanupDirectory(tempDir);
                    return new SegmentationResult(List.of(audioPath), null);
                }
                log.info("Segmented audio {} into {} parts", audioPath, segments.size());
                return new SegmentationResult(segments, tempDir);
            }
        } catch (IOException ex) {
            log.error("Failed to run ffmpeg for {}", audioPath, ex);
            cleanupDirectory(tempDir);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("ffmpeg segmentation interrupted for {}", audioPath, ex);
            cleanupDirectory(tempDir);
        }
        return new SegmentationResult(List.of(audioPath), null);
    }

    public void cleanup(SegmentationResult result) {
        if (result == null || result.tempDirectory() == null) {
            return;
        }
        try {
            for (Path path : result.segments()) {
                Files.deleteIfExists(path);
            }
            Files.deleteIfExists(result.tempDirectory());
        } catch (IOException ex) {
            log.warn("Failed to cleanup segmentation temp directory {}", result.tempDirectory(), ex);
        }
    }

    private void captureLogs(Process process) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.debug("[ffmpeg] {}", line);
            }
        } catch (IOException ex) {
            log.debug("Failed to read ffmpeg output: {}", ex.getMessage());
        }
    }

    private int waitFor(Process process, Duration timeout) throws InterruptedException {
        long millis = timeout.toMillis();
        long start = System.currentTimeMillis();
        while (process.isAlive() && System.currentTimeMillis() - start < millis) {
            Thread.sleep(500);
        }
        if (process.isAlive()) {
            process.destroyForcibly();
            throw new InterruptedException("ffmpeg process timed out");
        }
        return process.exitValue();
    }

    private void cleanupDirectory(Path directory) {
        if (directory == null) {
            return;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            for (Path path : stream.collect(Collectors.toList())) {
                Files.deleteIfExists(path);
            }
            Files.deleteIfExists(directory);
        } catch (IOException ex) {
            log.debug("Failed to cleanup temp directory {}", directory, ex);
        }
    }

    private String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    public record SegmentationResult(List<Path> segments, Path tempDirectory) {
        public boolean hasGeneratedSegments() {
            return tempDirectory != null;
        }
    }
}
