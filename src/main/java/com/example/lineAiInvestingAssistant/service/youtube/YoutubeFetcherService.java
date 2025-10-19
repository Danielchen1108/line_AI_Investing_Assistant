package com.example.lineAiInvestingAssistant.service.youtube;

import com.example.lineAiInvestingAssistant.entity.youtube.YoutubeAuthor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.StringReader;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

@Slf4j
@Service
public class YoutubeFetcherService {

    private static final String FEED_ENDPOINT = "https://www.youtube.com/feeds/videos.xml?channel_id=";
    private static final DateTimeFormatter FEED_DATE_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final RestTemplate restTemplate;
    private final int maxResults;

    public YoutubeFetcherService(RestTemplateBuilder restTemplateBuilder,
                                 @Value("${youtube.fetch.max-results:10}") int maxResults) {
        this.restTemplate = restTemplateBuilder.build();
        this.maxResults = Math.max(1, maxResults);
    }

    public List<YoutubeVideoPayload> fetchRecentVideos(YoutubeAuthor author) {
        if (author == null || !StringUtils.hasText(author.getChannelId())) {
            log.warn("Cannot fetch videos without channelId");
            return List.of();
        }

        String feedUrl = FEED_ENDPOINT + author.getChannelId();
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(feedUrl, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || !StringUtils.hasText(response.getBody())) {
                log.warn("Empty feed response for channel {}", author.getChannelId());
                return List.of();
            }
            return parseFeed(response.getBody());
        } catch (Exception ex) {
            log.error("Failed to fetch RSS feed for channel {}: {}", author.getChannelId(), ex.getMessage(), ex);
            return List.of();
        }
    }

    private List<YoutubeVideoPayload> parseFeed(String xml) {
        List<YoutubeVideoPayload> results = new ArrayList<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(new InputSource(new StringReader(xml)));

            NodeList entries = document.getElementsByTagName("entry");
            for (int i = 0; i < entries.getLength() && results.size() < maxResults; i++) {
                Element entry = (Element) entries.item(i);
                String videoId = textContent(entry, "yt:videoId");
                if (!StringUtils.hasText(videoId)) {
                    // fallback to entry id
                    String entryId = textContent(entry, "id");
                    if (StringUtils.hasText(entryId) && entryId.startsWith("yt:video:")) {
                        videoId = entryId.substring("yt:video:".length());
                    }
                }
                if (!StringUtils.hasText(videoId)) {
                    continue;
                }

                String title = textContent(entry, "title");
                OffsetDateTime publishedAt = parsePublishedAt(textContent(entry, "published"));
                results.add(new YoutubeVideoPayload(videoId, title, publishedAt));
            }
        } catch (Exception ex) {
            log.error("Failed to parse YouTube feed", ex);
            return List.of();
        }
        return results;
    }

    private OffsetDateTime parsePublishedAt(String published) {
        if (!StringUtils.hasText(published)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(published, FEED_DATE_FORMATTER);
        } catch (DateTimeParseException ex) {
            log.debug("Cannot parse published date [{}]: {}", published, ex.getMessage());
            return null;
        }
    }

    private String textContent(Element parent, String tagName) {
        NodeList nodes = parent.getElementsByTagName(tagName);
        if (nodes.getLength() == 0) {
            if (tagName.contains(":")) {
                String[] parts = tagName.split(":", 2);
                String namespace = parent.lookupNamespaceURI(parts[0]);
                if (namespace != null) {
                    NodeList nsNodes = parent.getElementsByTagNameNS(namespace, parts[1]);
                    if (nsNodes.getLength() > 0) {
                        return nsNodes.item(0).getTextContent();
                    }
                }
            }
            return null;
        }
        return nodes.item(0).getTextContent();
    }

    public record YoutubeVideoPayload(String videoId, String title, OffsetDateTime publishedAt) {
    }
}
