package com.example.lineAiInvestingAssistant.entity.youtube;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "channel_analyses")
public class ChannelAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "channel_id", nullable = false, length = 100)
    private String channelId;

    @Column(name = "channel_name", nullable = false, length = 255)
    private String channelName;

    @Column(name = "transcript_file", length = 500)
    private String transcriptFile;

    @Column(name = "analysis_text", columnDefinition = "LONGTEXT")
    private String analysisText;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public ChannelAnalysis() {
    }

    public ChannelAnalysis(String channelId, String channelName, String transcriptFile, String analysisText) {
        this.channelId = channelId;
        this.channelName = channelName;
        this.transcriptFile = transcriptFile;
        this.analysisText = analysisText;
    }

    public Long getId() {
        return id;
    }

    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public String getChannelName() {
        return channelName;
    }

    public void setChannelName(String channelName) {
        this.channelName = channelName;
    }

    public String getTranscriptFile() {
        return transcriptFile;
    }

    public void setTranscriptFile(String transcriptFile) {
        this.transcriptFile = transcriptFile;
    }

    public String getAnalysisText() {
        return analysisText;
    }

    public void setAnalysisText(String analysisText) {
        this.analysisText = analysisText;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
