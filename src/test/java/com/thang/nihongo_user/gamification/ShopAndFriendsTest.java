package com.thang.nihongo_user.gamification;

import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.model.StudyCard;
import com.thang.nihongo_user.repository.LearnerNameClient;
import com.thang.nihongo_user.repository.StudyCardRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = ShopAndFriendsTest.Config.class)
class ShopAndFriendsTest {
    @TestConfiguration
    @EntityScan(basePackageClasses = {StudyCard.class, XpEvent.class})
    @EnableJpaRepositories(basePackageClasses = {StudyCardRepository.class, XpEventRepository.class})
    @Import({ShopService.class, FriendService.class, XpLedger.class, TodayCache.class, LearnerNames.class})
    static class Config {}

    @Autowired ShopService shop;
    @Autowired FriendService friends;
    @Autowired XpLedger ledger;
    @Autowired DuelRepository duels;
    @MockitoBean LearnerNameClient names;
    @MockitoBean InternalCredentials internal;
    @MockitoBean CultivationService cultivation;

    private void coins(String user, int amount) {
        ledger.award(new GameEvents.XpEarned(user, "seed:" + amount, XpKind.LESSON, amount, LocalDate.of(2026, 10, 1)));
    }

    @Test void buyingNeedsEnoughCoinsAndEquipsTheItem() {
        coins("s", 350);
        var error = assertThrows(ResponseStatusException.class, () -> shop.buy("s", "FRAME_WAVE"));
        assertTrue(error.getReason().contains("Chưa đủ xu"));
        var after = shop.buy("s", "FRAME_SAKURA");
        assertEquals(50, after.coins());
        assertEquals("FRAME_SAKURA", after.frame());
        assertThrows(ResponseStatusException.class, () -> shop.buy("s", "FRAME_SAKURA"), "bought once");
        assertThrows(ResponseStatusException.class, () -> shop.equip("s", "TITLE_SAMURAI", null), "not owned");
        assertNull(shop.equip("s", null, Cosmetic.Type.FRAME).frame());
        assertEquals(350, ledger.profile("s").getTotalXp(), "spending coins never lowers XP");
    }

    @Test void friendCodesRequestsAndAcceptance() {
        when(names.displayNames(any(), anyList())).thenAnswer(i -> ((List<String>) i.getArgument(1)).stream()
                .map(id -> new LearnerNameClient.DisplayName(id, "Tên " + id)).toList());
        String codeOfB = friends.friends("b").myCode();
        assertEquals(6, codeOfB.length());
        assertEquals(codeOfB, friends.friends("b").myCode(), "the code is kept");
        assertThrows(ResponseStatusException.class, () -> friends.add("b", new FriendService.AddByCode(codeOfB)));

        var a = friends.add("a", new FriendService.AddByCode(codeOfB.toLowerCase()));
        assertEquals(1, a.outgoing().size());
        assertThrows(ResponseStatusException.class, () -> friends.add("a", new FriendService.AddByCode(codeOfB)));
        var b = friends.friends("b");
        assertEquals("Tên a", b.incoming().get(0).name());
        var accepted = friends.accept("b", b.incoming().get(0).id());
        assertEquals(1, accepted.friends().size());
        when(cultivation.saved(any())).thenReturn(java.util.Map.of("a", Realm.TRUC_CO.view(40)));
        assertEquals("Trúc Cơ trung kỳ", friends.friends("b").friends().get(0).realm().fullName());
        assertEquals("a", friends.friendOf("b", accepted.friends().get(0).id()));
        assertThrows(ResponseStatusException.class, () -> friends.friendOf("c", accepted.friends().get(0).id()));

        // Duel invites show up in the friend list until they expire.
        var duel = new Duel();
        duel.setId("d-1"); duel.setCode("ABC123"); duel.setCourseId(4L); duel.setMode(com.thang.nihongo_user.service.WordGameService.Mode.KANJI);
        duel.setQuestions("[]"); duel.setCreator("a"); duel.setInvited("b"); duel.setCreatedAt(LocalDateTime.now());
        duels.save(duel);
        assertEquals("Tên a", friends.friends("b").invites().get(0).from());

        assertTrue(friends.remove("a", accepted.friends().get(0).id()).friends().isEmpty());
    }

    @Test void requestingSomeoneWhoAskedFirstAcceptsAtOnce() {
        String codeOfY = friends.friends("y").myCode();
        String codeOfX = friends.friends("x").myCode();
        friends.add("x", new FriendService.AddByCode(codeOfY));
        var y = friends.add("y", new FriendService.AddByCode(codeOfX));
        assertEquals(1, y.friends().size());
        assertTrue(y.incoming().isEmpty());
    }
}
