package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** XP, daily quests, streak freezes and badges of the signed-in learner. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/game")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class GamificationController {
    private final GamificationService game;
    private final BossService boss;
    private final JourneyService journeys;
    private final LeagueService leagues;
    private final ShopService shop;
    private final FriendService friends;
    private final PracticeRewardService practice;
    private final TrialService trials;
    private final TrialSpeech speech;
    private final Breakthroughs breakthroughs;

    public record StartTrial(Trial.Type type, Integer target) {}
    /** {@code spoken}: {@code choice} was said, not typed; absent means typed. */
    public record TrialAnswer(Integer index, String choice, boolean spoken) {}

    /** Today's quests, XP, streak and freezes; also applies freezes and grants rewards that became due. */
    @PostMapping("/today")
    public GamificationService.Today today(@AuthenticationPrincipal Jwt jwt) {
        return game.today(jwt.getSubject(), jwt.getClaimAsString("email"));
    }

    @GetMapping("/profile")
    public GamificationService.Profile profile(@AuthenticationPrincipal Jwt jwt) {
        return game.profile(jwt.getSubject());
    }

    /** The new badges have been shown to the learner. */
    @PostMapping("/badges/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal Jwt jwt) {
        game.seen(jwt.getSubject());
    }

    /** This week's boss made of the learner's wrong answers. */
    @GetMapping("/boss")
    public BossService.State boss(@AuthenticationPrincipal Jwt jwt) {
        return boss.state(jwt.getSubject());
    }

    @PostMapping("/boss")
    public BossService.State summon(@AuthenticationPrincipal Jwt jwt) {
        return boss.start(jwt.getSubject());
    }

    /** The course's lessons as a trip through Japan; also rewards newly finished stops. */
    @GetMapping("/journey/{courseId}")
    public JourneyService.Journey journey(@PathVariable Long courseId, @AuthenticationPrincipal Jwt jwt) {
        return journeys.journey(jwt.getSubject(), courseId);
    }

    /** This week's league group of the learner. */
    @GetMapping("/league")
    public LeagueService.Board league(@AuthenticationPrincipal Jwt jwt) {
        return leagues.board(jwt.getSubject());
    }

    // ---------------------------------------------------------------- cultivation

    /** The learner's realm, what fills it, and the tests they can take now. */
    @GetMapping("/cultivation")
    public TrialService.State cultivation(@AuthenticationPrincipal Jwt jwt) {
        return trials.state(jwt.getSubject());
    }

    /** Starts a stage test, a tribulation or an entrance test (or returns the unfinished one). {@code target}: the realm an entrance test opens. */
    @PostMapping("/trials")
    public TrialService.TrialView startTrial(@RequestBody StartTrial request, @AuthenticationPrincipal Jwt jwt) {
        var trial = trials.start(jwt.getSubject(), request.type(), request.target());
        speech.prepare(trials.speeches(jwt.getSubject(), trial.id()));
        return trial;
    }

    @PostMapping("/trials/{id}/next")
    public TrialService.QuestionView nextTrialQuestion(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return trials.next(jwt.getSubject(), id);
    }

    /** Audio of the oral question on screen; its text (JSON) while the voice engine is unavailable. */
    @GetMapping("/trials/{id}/speech")
    public ResponseEntity<?> trialSpeech(@PathVariable String id, @RequestParam int index, @AuthenticationPrincipal Jwt jwt) {
        return speech.speech(trials.speech(jwt.getSubject(), id, index));
    }

    /** A sample sentence for trying the speaker before a test. */
    @GetMapping("/speech-sample")
    public ResponseEntity<?> speechSample() {
        return speech.speech(TrialSpeech.SAMPLE);
    }

    @PostMapping("/trials/{id}/answers")
    public TrialService.Answer answerTrial(@PathVariable String id, @RequestBody TrialAnswer answer, @AuthenticationPrincipal Jwt jwt) {
        return trials.answer(jwt.getSubject(), id, answer.index(), answer.choice(), answer.spoken());
    }

    // ---------------------------------------------------------------- shop

    @GetMapping("/shop")
    public ShopService.Shop shop(@AuthenticationPrincipal Jwt jwt) {
        return shop.shop(jwt.getSubject());
    }

    @PostMapping("/shop/{code}/buy")
    public ShopService.Shop buy(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        return shop.buy(jwt.getSubject(), code);
    }

    @PostMapping("/shop/{code}/equip")
    public ShopService.Shop equip(@PathVariable String code, @AuthenticationPrincipal Jwt jwt) {
        return shop.equip(jwt.getSubject(), code, null);
    }

    /** Takes off the worn frame or title ({@code type} FRAME or TITLE). */
    @PostMapping("/shop/unequip/{type}")
    public ShopService.Shop unequip(@PathVariable Cosmetic.Type type, @AuthenticationPrincipal Jwt jwt) {
        return shop.equip(jwt.getSubject(), null, type);
    }

    // ---------------------------------------------------------------- friends

    @GetMapping("/friends")
    public FriendService.Friends friends(@AuthenticationPrincipal Jwt jwt) {
        return friends.friends(jwt.getSubject());
    }

    @PostMapping("/friends")
    public FriendService.Friends addFriend(@RequestBody FriendService.AddByCode request, @AuthenticationPrincipal Jwt jwt) {
        return friends.add(jwt.getSubject(), request);
    }

    @PostMapping("/friends/{id}/accept")
    public FriendService.Friends accept(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return friends.accept(jwt.getSubject(), id);
    }

    @DeleteMapping("/friends/{id}")
    public FriendService.Friends removeFriend(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return friends.remove(jwt.getSubject(), id);
    }

    // ---------------------------------------------------------------- practice rewards

    /** A kanji written with the right stroke order (checked in the browser). */
    @PostMapping("/practice/kanji")
    public PracticeRewardService.Reward kanji(@RequestBody PracticeRewardService.Kanji written, @AuthenticationPrincipal Jwt jwt) {
        return practice.kanji(jwt.getSubject(), written);
    }

    /** Learners who reached a new realm or stage in the last day; new ones arrive on {@link Breakthroughs#TOPIC}. */
    @GetMapping("/breakthroughs")
    public java.util.List<Breakthroughs.View> breakthroughs() {
        return breakthroughs.recent();
    }
}
