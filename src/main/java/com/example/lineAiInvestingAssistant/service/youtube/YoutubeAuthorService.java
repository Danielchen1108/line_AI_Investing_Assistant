package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import com.example.lineAiInvestingAssistant.repository.youtube.YoutubeAuthorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class YoutubeAuthorService {

    private final YoutubeAuthorRepository authorRepository;

    public YoutubeAuthorService(YoutubeAuthorRepository authorRepository) {
        this.authorRepository = authorRepository;
    }

    @Transactional(readOnly = true)
    public List<YoutubeAuthor> findActiveAuthors() {
        return authorRepository.findAll()
                .stream()
                .filter(YoutubeAuthor::isActive)
                .toList();
    }

    @Transactional
    public YoutubeAuthor save(YoutubeAuthor author) {
        return authorRepository.save(author);
    }

    @Transactional(readOnly = true)
    public Optional<YoutubeAuthor> findByChannelId(String channelId) {
        return authorRepository.findByChannelId(channelId);
    }

    @Transactional
    public void markFetched(YoutubeAuthor author, LocalDateTime fetchTime) {
        author.setLastFetched(fetchTime);
        authorRepository.save(author);
    }
}
