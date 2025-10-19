package com.example.lineAiInvestingAssistant.repository.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.ChannelAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChannelAnalysisRepository extends JpaRepository<ChannelAnalysis, Long> {
}
