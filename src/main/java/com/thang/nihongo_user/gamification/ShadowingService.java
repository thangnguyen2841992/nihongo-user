package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.GrammarQuizService;
import com.thang.nihongo_user.service.JapaneseReadingService;
import com.thang.nihongo_user.service.VocabularyDeckService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Shadowing ("Karaoke nói theo"): the learner listens to a sentence of the course, says it, and the browser's speech
 * recognition writes down what it heard. The server compares the sounds of both (both are turned into kana with
 * Kuromoji, so kanji written differently still match) and scores 0–100. A line scored at least {@link #PASS_SCORE}
 * earns XP once a day, up to {@link #DAILY_XP_LINES} lines a day.
 *
 * <p>Sentences come from the course: the example sentences of the vocabulary deck, and the grammar bank's sentences
 * (with the blank filled in with the answer).
 */
@Service
@RequiredArgsConstructor
public class ShadowingService {
    public static final int PASS_SCORE = 60;
    public static final int LINE_XP = 3;
    public static final int DAILY_XP_LINES = 30;
    static final int MAX_TRANSCRIPT = 300;
    private static final Pattern JAPANESE = Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}]");
    private static final String BLANK = "＿＿";

    public record Line(String ref, int unit, String japanese, String vietnamese, String hint) {}
    public record Lines(String level, List<Integer> units, List<Line> lines) {}
    public record Attempt(String ref, String transcript) {}
    public record Graded(String ref, int score, boolean passed, String expectedKana, String heardKana, int xp,
                         long linesToday, int dailyLimit) {}
    public record Dictation(String ref, String text) {}
    public record DictationResult(String ref, int score, boolean passed, String japanese, String expectedKana,
                                  String typedKana, int xp, long linesToday, int dailyLimit) {}

    public static final int DICTATION_PASS = 80;
    public static final int DICTATION_XP = 3;
    public static final int DICTATION_DAILY = 30;

    private final VocabularyDeckService decks;
    private final GrammarQuizService grammar;
    private final JapaneseReadingService readings;
    private final XpEventRepository events;
    private final ApplicationEventPublisher publisher;
    Clock clock = Clock.systemDefaultZone();

    /** Sentences of each course: built from static content, so they are kept a while instead of rebuilt per request. */
    private final com.github.benmanes.caffeine.cache.Cache<Long, Lines> cache = com.github.benmanes.caffeine.cache.Caffeine
            .newBuilder().maximumSize(200).expireAfterWrite(java.time.Duration.ofMinutes(30)).build();

    public Lines lines(String userId, Long courseId) {
        var deck = decks.get(userId, courseId); // course access check, every time
        return cache.get(courseId, id -> build(userId, id, deck));
    }

    private Lines build(String userId, Long courseId, VocabularyDeckService.Deck deck) {
        List<Line> lines = new ArrayList<>();
        for (var card : deck.cards()) {
            String ja = clean(card.exampleJapanese());
            if (!ja.isEmpty() && JAPANESE.matcher(ja).find() && ja.length() <= 80)
                lines.add(new Line("ex-" + card.number(), card.unit(), ja, clean(card.exampleVietnamese()),
                        clean(card.word()) + " — " + clean(card.meaning())));
        }
        GrammarQuizService.Bank bank = null;
        try {
            bank = grammar.bank(userId, courseId);
        } catch (ResponseStatusException none) {
            // Some courses have no grammar bank: the deck's examples are enough.
        }
        if (bank != null) {
            for (var q : bank.questions()) {
                String ja = grammarSentence(q);
                if (!ja.isEmpty() && ja.length() <= 80)
                    lines.add(new Line("gr-" + q.id(), q.unit(), ja, "", clean(q.grammar())));
            }
        }
        List<Integer> units = lines.stream().map(Line::unit).distinct().sorted().toList();
        return new Lines(deck.level(), units, lines);
    }

    /** The Japanese text of a line (for its audio), only from the learner's own course. */
    public String text(String userId, Long courseId, String ref) {
        return line(userId, courseId, ref).japanese();
    }

    public Graded grade(String userId, Long courseId, Attempt attempt) {
        if (attempt == null || attempt.ref() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu câu luyện.");
        String transcript = attempt.transcript() == null ? "" : Normalizer.normalize(attempt.transcript(), Normalizer.Form.NFKC).strip();
        if (transcript.length() > MAX_TRANSCRIPT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu nói quá dài.");
        var line = line(userId, courseId, attempt.ref());
        String expected = readings.kanaReading(line.japanese());
        String heard = readings.kanaReading(transcript);
        int score = score(expected, heard);
        boolean passed = score >= PASS_SCORE;
        LocalDate today = LocalDate.now(clock);
        long linesToday = events.countKindOn(userId, XpKind.SHADOWING, today);
        int xp = 0;
        String key = "shadow:" + courseId + ":" + line.ref() + ":" + today;
        if (passed && linesToday < DAILY_XP_LINES && !events.existsByUserIdAndSourceKey(userId, key)) {
            GameEvents.award(publisher, userId, key, XpKind.SHADOWING, LINE_XP, today);
            xp = LINE_XP;
            linesToday++;
        }
        return new Graded(line.ref(), score, passed, expected, heard, xp, linesToday, DAILY_XP_LINES);
    }

    /**
     * Dictation: the learner typed what they heard (kana or kanji, IME output). Compared by sound like shadowing, but a
     * stricter pass mark since the learner could replay the audio. Returns the sentence so the learner can check it.
     */
    public DictationResult dictation(String userId, Long courseId, Dictation attempt) {
        if (attempt == null || attempt.ref() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu câu luyện.");
        String typed = attempt.text() == null ? "" : Normalizer.normalize(attempt.text(), Normalizer.Form.NFKC).strip();
        if (typed.length() > MAX_TRANSCRIPT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu trả lời quá dài.");
        var line = line(userId, courseId, attempt.ref());
        String expected = readings.kanaReading(line.japanese());
        String heard = readings.kanaReading(typed);
        int score = score(expected, heard);
        boolean passed = score >= DICTATION_PASS;
        LocalDate today = LocalDate.now(clock);
        long done = events.countKindOn(userId, XpKind.DICTATION, today);
        int xp = 0;
        String key = "dictation:" + courseId + ":" + line.ref() + ":" + today;
        if (passed && done < DICTATION_DAILY && !events.existsByUserIdAndSourceKey(userId, key)) {
            GameEvents.award(publisher, userId, key, XpKind.DICTATION, DICTATION_XP, today);
            xp = DICTATION_XP;
            done++;
        }
        return new DictationResult(line.ref(), score, passed, line.japanese(), expected, heard, xp, done, DICTATION_DAILY);
    }

    /** Similarity of two kana strings, 0–100 (edit distance relative to the expected length). */
    public static int score(String expected, String heard) {
        if (expected.isEmpty()) return 0;
        if (heard.isEmpty()) return 0;
        int distance = distance(expected, heard);
        double ratio = 1.0 - (double) distance / Math.max(expected.length(), heard.length());
        return (int) Math.round(Math.max(0, ratio) * 100);
    }

    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1], current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous; previous = current; current = swap;
        }
        return previous[b.length()];
    }

    /** A grammar question as one full Japanese sentence, or empty when it has none. */
    public static String grammarSentence(GrammarQuizService.Question q) {
        if ("MATCH".equals(q.kind())) return "";
        String sentence = clean(q.sentence());
        String answer = clean(q.answer());
        if ("FORM".equals(q.kind()) && sentence.contains(BLANK)) return sentence.replace(BLANK, answer).replaceAll("\\s+", " ").strip();
        if (!sentence.isEmpty() && !sentence.contains(BLANK) && JAPANESE.matcher(sentence).find()) return sentence;
        // Some usage questions ask for the right sentence: then the answer is the Japanese sentence.
        if (sentence.isEmpty() && JAPANESE.matcher(answer).find() && answer.matches(".*[。？！?]$")) return answer;
        return "";
    }

    private Line line(String userId, Long courseId, String ref) {
        if (ref == null || ref.length() > 60) throw notFound();
        return lines(userId, courseId).lines().stream().filter(l -> l.ref().equals(ref)).findFirst()
                .orElseThrow(ShadowingService::notFound);
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu luyện này.");
    }
}
