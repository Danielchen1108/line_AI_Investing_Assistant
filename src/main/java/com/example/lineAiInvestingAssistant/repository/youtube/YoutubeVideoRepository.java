package com.example.lineAiInvestingAssistant.repository.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeVideo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface YoutubeVideoRepository extends JpaRepository<YoutubeVideo, Long> {

    Optional<YoutubeVideo> findByVideoId(String videoId);
}
