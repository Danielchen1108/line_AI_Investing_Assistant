package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeVideo;
import com.example.lineAiInvestingAssistant.repository.youtube.YoutubeVideoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class YoutubeVideoService {

    private final YoutubeVideoRepository videoRepository;

    public YoutubeVideoService(YoutubeVideoRepository videoRepository) {
        this.videoRepository = videoRepository;
    }

    @Transactional
    public YoutubeVideo saveOrUpdate(YoutubeVideo video) {
        Optional<YoutubeVideo> existing = videoRepository.findByVideoId(video.getVideoId());
        if (existing.isPresent()) {
            YoutubeVideo current = existing.get();
            current.setTitle(video.getTitle());
            current.setPublishedAt(video.getPublishedAt());
            current.setTranscript(video.getTranscript());
            current.setCleanText(video.getCleanText());
            current.setSummary(video.getSummary());
            current.setSentiment(video.getSentiment());
            current.setEventType(video.getEventType());
            current.setStocks(video.getStocks());
            current.setAudioPath(video.getAudioPath());
            return videoRepository.save(current);
        }
        return videoRepository.save(video);
    }
}
