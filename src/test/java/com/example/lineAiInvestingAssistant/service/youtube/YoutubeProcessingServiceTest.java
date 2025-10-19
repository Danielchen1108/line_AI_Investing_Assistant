package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.ChannelAnalysis;
import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeVideo;
import com.example.lineAiInvestingAssistant.repository.youtube.ChannelAnalysisRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class YoutubeProcessingServiceTest {

    @Mock
    private YoutubeFetcherService fetcherService;
    @Mock
    private YoutubeVideoService videoService;
    @Mock
    private YoutubeAudioDownloadService audioDownloadService;
    @Mock
    private GeminiTranscriptionService transcriptionService;
    @Mock
    private GeminiSummaryService highlightService;
    @Mock
    private AudioSegmentationService segmentationService;
    @Mock
    private ChannelAnalysisRepository channelAnalysisRepository;
    @Captor
    private ArgumentCaptor<YoutubeVideo> videoCaptor;
    @Captor
    private ArgumentCaptor<ChannelAnalysis> analysisCaptor;
    @TempDir
    Path transcriptDir;

    private YoutubeProcessingService processingService;

    @BeforeEach
    void setUp() {
        processingService = new YoutubeProcessingService(
                fetcherService,
                new TextCleanerService(),
                new NlpAnalyzerService(),
                videoService,
                audioDownloadService,
                transcriptionService,
                highlightService,
                segmentationService,
                channelAnalysisRepository,
                transcriptDir.toString()
        );
    }

    @Test
    void processAuthor_downloadsAndStoresArtifacts() throws Exception {
        YoutubeAuthor author = new YoutubeAuthor();
        author.setName("股癌");
        author.setChannelId("UC23rnlQU_qE3cec9x709peA");

        OffsetDateTime publishedAt = OffsetDateTime.parse("2024-10-18T10:15:30+00:00");
        YoutubeFetcherService.YoutubeVideoPayload payload =
                new YoutubeFetcherService.YoutubeVideoPayload("video123", "股癌最新一集", publishedAt);

        Path audioPath = Path.of("D:", "SideProject", "youtubemp3", "股癌-20241018.mp3");
        AudioSegmentationService.SegmentationResult segmentResult =
                new AudioSegmentationService.SegmentationResult(List.of(audioPath), null);

        when(fetcherService.fetchRecentVideos(author)).thenReturn(List.of(payload));
        when(audioDownloadService.downloadAudio(author, payload)).thenReturn(Optional.of(audioPath));
        when(segmentationService.segment(audioPath)).thenReturn(segmentResult);
        when(transcriptionService.transcribeFile(audioPath.toString()))
                .thenReturn(Optional.of("這是一段測試逐字稿"));
        when(highlightService.summarize("股癌最新一集", "這是一段測試逐字稿"))
                .thenReturn(Optional.of("• 市場重點一\n• 市場重點二"));

        var results = processingService.processAuthor(author);

        verify(fetcherService).fetchRecentVideos(author);
        verify(audioDownloadService).downloadAudio(author, payload);
        verify(segmentationService).segment(audioPath);
        verify(transcriptionService).transcribeFile(audioPath.toString());
        verify(segmentationService).cleanup(segmentResult);
        verify(highlightService).summarize("股癌最新一集", "這是一段測試逐字稿");
        verify(videoService).saveOrUpdate(videoCaptor.capture());
        verify(channelAnalysisRepository, times(1)).save(analysisCaptor.capture());

        YoutubeVideo savedVideo = videoCaptor.getValue();
        assertThat(savedVideo.getTitle()).isEqualTo("股癌最新一集");
        assertThat(savedVideo.getTranscript()).isEqualTo("這是一段測試逐字稿");
        assertThat(savedVideo.getSummary()).isNull();

        assertThat(results).hasSize(1);
        YoutubeProcessingService.VideoProcessingResult result = results.get(0);
        assertThat(result.analysisText()).isEqualTo("• 市場重點一\n• 市場重點二");
        assertThat(result.transcriptFile()).isEqualTo("股癌-20241018.txt");
        assertThat(result.analysisFile()).isEqualTo("股癌最新一集_analysis.txt");

        Path transcriptFile = transcriptDir.resolve("股癌-20241018.txt");
        assertThat(Files.exists(transcriptFile)).isTrue();
        assertThat(Files.readString(transcriptFile)).isEqualTo("這是一段測試逐字稿");

        Path analysisFile = transcriptDir.resolve("股癌最新一集_analysis.txt");
        assertThat(Files.exists(analysisFile)).isTrue();
        assertThat(Files.readString(analysisFile)).isEqualTo("• 市場重點一\n• 市場重點二");

        ChannelAnalysis savedAnalysis = analysisCaptor.getValue();
        assertThat(savedAnalysis.getChannelId()).isEqualTo("UC23rnlQU_qE3cec9x709peA");
        assertThat(savedAnalysis.getChannelName()).isEqualTo("股癌");
        assertThat(savedAnalysis.getTranscriptFile()).isEqualTo("股癌-20241018.txt");
        assertThat(savedAnalysis.getAnalysisText()).isEqualTo("• 市場重點一\n• 市場重點二");
    }

    @Test
    void processAuthor_withExistingTranscriptFile_overwritesAndStoresAnalysis() throws Exception {
        YoutubeAuthor author = new YoutubeAuthor();
        author.setName("股癌");
        author.setChannelId("UC23rnlQU_qE3cec9x709peA");

        OffsetDateTime publishedAt = OffsetDateTime.parse("2024-11-10T08:00:00+00:00");
        YoutubeFetcherService.YoutubeVideoPayload payload =
                new YoutubeFetcherService.YoutubeVideoPayload("video456", "股癌市場快訊", publishedAt);

        Path audioPath = Path.of("D:", "SideProject", "youtubemp3", "股癌-20241110.mp3");
        AudioSegmentationService.SegmentationResult segmentResult =
                new AudioSegmentationService.SegmentationResult(List.of(audioPath), null);

        // 預先建立一份舊的逐字稿檔案，確保流程會覆寫並重新分析
        Path preExistingTranscript = transcriptDir.resolve("股癌-20241110.txt");
        Files.writeString(preExistingTranscript, "這是舊的逐字稿，應被覆寫", StandardCharsets.UTF_8);

        when(fetcherService.fetchRecentVideos(author)).thenReturn(List.of(payload));
        when(audioDownloadService.downloadAudio(author, payload)).thenReturn(Optional.of(audioPath));
        when(segmentationService.segment(audioPath)).thenReturn(segmentResult);
        when(transcriptionService.transcribeFile(audioPath.toString()))
                .thenReturn(Optional.of("全新的市場資訊逐字稿內容"));
        when(highlightService.summarize("股癌市場快訊", "全新的市場資訊逐字稿內容"))
                .thenReturn(Optional.of("• 新市場主題一\n• 新市場主題二"));

        var results = processingService.processAuthor(author);

        verify(fetcherService).fetchRecentVideos(author);
        verify(audioDownloadService).downloadAudio(author, payload);
        verify(segmentationService).segment(audioPath);
        verify(transcriptionService).transcribeFile(audioPath.toString());
        verify(segmentationService).cleanup(segmentResult);
        verify(highlightService).summarize("股癌市場快訊", "全新的市場資訊逐字稿內容");
        verify(videoService).saveOrUpdate(videoCaptor.capture());
        verify(channelAnalysisRepository, times(1)).save(analysisCaptor.capture());

        YoutubeVideo savedVideo = videoCaptor.getValue();
        assertThat(savedVideo.getTitle()).isEqualTo("股癌市場快訊");
        assertThat(savedVideo.getTranscript()).isEqualTo("全新的市場資訊逐字稿內容");
        assertThat(savedVideo.getSummary()).isNull();

        assertThat(results).hasSize(1);
        YoutubeProcessingService.VideoProcessingResult result = results.get(0);
        assertThat(result.analysisText()).isEqualTo("• 新市場主題一\n• 新市場主題二");
        assertThat(result.transcriptFile()).isEqualTo("股癌-20241110.txt");
        assertThat(result.analysisFile()).isEqualTo("股癌市場快訊_analysis.txt");

        Path transcriptFile = transcriptDir.resolve("股癌-20241110.txt");
        assertThat(Files.exists(transcriptFile)).isTrue();
        assertThat(Files.readString(transcriptFile)).isEqualTo("全新的市場資訊逐字稿內容");

        Path analysisFile = transcriptDir.resolve("股癌市場快訊_analysis.txt");
        assertThat(Files.exists(analysisFile)).isTrue();
        assertThat(Files.readString(analysisFile)).isEqualTo("• 新市場主題一\n• 新市場主題二");

        ChannelAnalysis savedAnalysis = analysisCaptor.getValue();
        assertThat(savedAnalysis.getChannelId()).isEqualTo("UC23rnlQU_qE3cec9x709peA");
        assertThat(savedAnalysis.getChannelName()).isEqualTo("股癌");
        assertThat(savedAnalysis.getTranscriptFile()).isEqualTo("股癌-20241110.txt");
        assertThat(savedAnalysis.getAnalysisText()).isEqualTo("• 新市場主題一\n• 新市場主題二");
    }
}
