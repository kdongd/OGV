package com.ogv.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

@RestController
public class WeeklyLineup {
    private static final Logger log = LoggerFactory.getLogger(WeeklyLineup.class);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String FIELDS = "caption,permalink,timestamp,media_type,media_url,children{media_type,media_url,thumbnail_url}";
    private static final Pattern LINEUP_TAG = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_])#OGVLINEUP(?![\\p{L}\\p{M}\\p{N}_])");
    private static final Pattern SUNDAY = Pattern.compile("(?m)^\\h*(\\d{1,2})/(\\d{1,2})\\h+SUN\\b");
    private final RestClient client;
    private final String account;
    private volatile Lineup current;

    public record Lineup(Instant publishedAt, LocalDate start, LocalDate end,
                         String cover, String poster, String permalink) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Feed(List<Post> data) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Post(String caption, String permalink, OffsetDateTime timestamp,
                @JsonProperty("media_type") String type, @JsonProperty("media_url") String image, Album children) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Album(List<Slide> data) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Slide(@JsonProperty("media_type") String type, @JsonProperty("media_url") String image,
                 @JsonProperty("thumbnail_url") String thumbnail) {}

    @Autowired
    public WeeklyLineup(@Value("${ogv.instagram.account-id:}") String account,
                        @Value("${ogv.instagram.token:}") String token) {
        this(account, token.isBlank() ? null : instagram(token));
    }

    WeeklyLineup(String account, RestClient client) {
        this.account = account;
        this.client = client;
    }

    private static RestClient instagram(String token) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return RestClient.builder().baseUrl("https://graph.instagram.com/v27.0")
                .requestFactory(factory).defaultHeaders(headers -> headers.setBearerAuth(token)).build();
    }

    // Only the scheduled job talks to Instagram. A visitor never triggers a Graph API call.
    @Scheduled(fixedDelay = 900000)
    void refresh() {
        if (client == null || !account.matches("[0-9]+")) return;
        try {
            var feed = client.get().uri("/{account}/media?fields={fields}&limit=12", account, FIELDS)
                    .retrieve().body(Feed.class);
            if (feed == null || feed.data() == null) return;
            // An empty, partial or out-of-order feed must not displace the last lineup.
            feed.data().stream().filter(Objects::nonNull)
                    .map(WeeklyLineup::extract).filter(Objects::nonNull)
                    .max(Comparator.comparing(Lineup::publishedAt))
                    .filter(next -> current == null || !next.publishedAt().isBefore(current.publishedAt()))
                    .ifPresent(next -> current = next);
        } catch (RestClientException e) {
            // Neither the access token nor the provider response belongs in the logs.
            log.warn("Could not refresh Instagram lineup ({})", e.getClass().getSimpleName());
        }
    }

    @GetMapping("/api/v1/lineup")
    public ResponseEntity<Lineup> lineup() {
        var result = current;
        if (result == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    static Lineup extract(Post post) {
        if (post.caption() == null || post.timestamp() == null || post.permalink() == null
                || !post.permalink().startsWith("https://www.instagram.com/")) return null;
        String caption = Normalizer.normalize(post.caption(), Normalizer.Form.NFKC).toUpperCase(Locale.ROOT);
        if (!LINEUP_TAG.matcher(caption).find()) return null;

        String cover;
        String poster;
        if ("IMAGE".equals(post.type())) {
            cover = poster = post.image();
        } else if ("CAROUSEL_ALBUM".equals(post.type()) && post.children() != null
                && post.children().data() != null && post.children().data().size() >= 2) {
            Slide first = post.children().data().getFirst();
            Slide second = post.children().data().get(1);
            if (first == null || second == null || !"IMAGE".equals(second.type())) return null;
            cover = "VIDEO".equals(first.type()) ? first.thumbnail() : first.image();
            poster = second.image();
        } else {
            return null;
        }
        if (poster == null || !poster.startsWith("https://")) return null;
        if (cover == null || !cover.startsWith("https://")) cover = poster;

        // Caption dates are optional display metadata, never a publication requirement.
        var start = readStart(caption, post.timestamp().atZoneSameInstant(SEOUL).toLocalDate());
        return new Lineup(post.timestamp().toInstant(), start, start == null ? null : start.plusDays(6),
                cover, poster, post.permalink());
    }

    private static LocalDate readStart(String caption, LocalDate posted) {
        var dates = SUNDAY.matcher(caption);
        if (!dates.find()) return null;
        int month = Integer.parseInt(dates.group(1));
        int year = posted.getYear();
        if (month - posted.getMonthValue() > 6) year--;
        if (posted.getMonthValue() - month > 6) year++;
        try {
            var start = LocalDate.of(year, month, Integer.parseInt(dates.group(2)));
            return start.getDayOfWeek() == DayOfWeek.SUNDAY ? start : null;
        } catch (DateTimeException invalidDate) {
            return null;
        }
    }
}
