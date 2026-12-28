package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.time.Duration;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Vocabulary flashcards of a course's textbook: Mimi Kara Oboeru N3 for N3 courses, Minna no Nihongo Shokyu II
 * (lessons 26-50, one unit per lesson) for N4 courses.
 */
@Service
@Slf4j
public class VocabularyDeckService {
    private static final Pattern N4_NAME = Pattern.compile("(?i)\\bN\\s*4\\b");
    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final IStaffClient staff;
    private final Deck mimiKaraN3;
    private final Deck minnaN4;
    /*
     * Whether a level is N4, by level id. Lesson auto-completion asks once per lesson (and the recount once per learner
     * and lesson), so without this every check was an HTTP call to staff-service. A level's name rarely changes:
     * "yes" is kept for an hour; "no" only for a minute, because a learner who sees no published book yet gets "no".
     */
    private final Cache<Long, Boolean> n4Levels = Caffeine.newBuilder().maximumSize(200)
            .expireAfter(new com.github.benmanes.caffeine.cache.Expiry<Long, Boolean>() {
                public long expireAfterCreate(Long level, Boolean n4, long now) {
                    return (n4 ? Duration.ofHours(1) : Duration.ofMinutes(1)).toNanos();
                }
                public long expireAfterUpdate(Long level, Boolean n4, long now, long left) { return expireAfterCreate(level, n4, now); }
                public long expireAfterRead(Long level, Boolean n4, long now, long left) { return left; }
            }).build();

    public VocabularyDeckService(ICourseRepository courses, IUserSubscriptionRepository subscriptions,
                                 IStaffClient staff, ObjectMapper mapper) throws IOException {
        this.courses = courses;
        this.subscriptions = subscriptions;
        this.staff = staff;
        this.mimiKaraN3 = load(mapper, "content/mimi-kara-n3-vocabulary.json");
        this.minnaN4 = load(mapper, "content/minna-2-vocabulary.json");
        if (mimiKaraN3.cards() == null || mimiKaraN3.cards().size() != 880
                || mimiKaraN3.totalCards() != mimiKaraN3.cards().size()) {
            throw new IllegalStateException("Bộ flashcard Mimi Kara N3 không đủ 880 thẻ");
        }
        if (mimiKaraN3.cards().stream().anyMatch(card ->
                card.exampleJapanese() == null || card.exampleJapanese().isBlank()
                        || card.exampleVietnamese() == null || card.exampleVietnamese().isBlank())) {
            throw new IllegalStateException("Bộ flashcard Mimi Kara N3 có thẻ thiếu câu ví dụ");
        }
        if (minnaN4.cards() == null || minnaN4.cards().size() < 800 || minnaN4.totalCards() != minnaN4.cards().size()
                || minnaN4.cards().stream().anyMatch(card -> card.unit() < 26 || card.unit() > 50
                || card.word() == null || card.word().isBlank() || card.meaning() == null || card.meaning().isBlank())) {
            throw new IllegalStateException("Bộ flashcard Minna no Nihongo II không hợp lệ");
        }
    }

    private static Deck load(ObjectMapper mapper, String path) throws IOException {
        try (var input = new ClassPathResource(path).getInputStream()) {
            return mapper.readValue(input, Deck.class);
        }
    }

    public Deck get(String userId, Long courseId) {
        var course = courses.findById(courseId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        if (course.getActive() != CourseStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học");
        }
        var deck = deckFor(course);
        if (deck == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Khóa học này chưa có bộ flashcard từ vựng");
        }
        if (!subscriptions.existsActive(userId, courseId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để học bộ flashcard này");
        }
        return deck;
    }

    /** The deck of a course (by its level), without access checks; null when the course has none. */
    public Deck forCourse(Course course) {
        return deckFor(course);
    }

    /** The deck of a JLPT level ("N4", "N3"), without access checks; null when there is none. */
    public Deck deckForLevel(String level) {
        return "N3".equalsIgnoreCase(level) ? mimiKaraN3 : "N4".equalsIgnoreCase(level) ? minnaN4 : null;
    }

    private Deck deckFor(Course course) {
        if (Long.valueOf(3).equals(course.getLevelId())) return mimiKaraN3;
        String name = course.getCourseName() == null ? "" : Normalizer.normalize(course.getCourseName(), Normalizer.Form.NFKC);
        if (N4_NAME.matcher(name).find()) return minnaN4;
        if (course.getLevelId() == null) return null;
        Boolean n4 = n4Levels.getIfPresent(course.getLevelId());
        if (n4 == null) {
            try {
                // The level id behind "N4" is data; the course's books carry the level name.
                var books = staff.getBooksByLevel(course.getLevelId());
                n4 = books != null && books.stream().anyMatch(book ->
                        book.getLevelName() != null && book.getLevelName().trim().toUpperCase(Locale.ROOT).equals("N4"));
                n4Levels.put(course.getLevelId(), n4);
            } catch (RuntimeException unavailable) {
                // Not cached: the next check asks again.
                log.warn("Cannot read the level of course {}: {}", course.getCourseId(), unavailable.toString());
                return null;
            }
        }
        return n4 ? minnaN4 : null;
    }

    public record Card(int number, int unit, String word, String reading, String meaning,
                       String sinoVietnamese, String exampleJapanese, String exampleVietnamese) {}
    public record Deck(String id, String title, String level, int totalCards, List<Card> cards) {}
}
