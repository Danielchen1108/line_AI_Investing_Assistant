package com.example.lineAiInvestingAssistant.repository.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface YoutubeAuthorRepository extends JpaRepository<YoutubeAuthor, Long> {

    Optional<YoutubeAuthor> findByChannelId(String channelId);
}
