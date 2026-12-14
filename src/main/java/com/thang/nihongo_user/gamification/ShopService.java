package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.*;

/** The coin shop: buy avatar frames and titles with coins (one coin per XP earned), and wear them. */
@Service
@RequiredArgsConstructor
public class ShopService {
    public record Item(String code, String type, String title, String description, int price, boolean owned,
                       boolean equipped) {}
    public record Shop(long coins, String frame, String title, List<Item> items) {}

    private final XpLedger ledger;
    private final OwnedCosmeticRepository owned;
    private final TodayCache cache;

    @Transactional
    public Shop shop(String userId) {
        return view(userId, ledger.profile(userId));
    }

    @Transactional
    public Shop buy(String userId, String code) {
        Cosmetic item = Cosmetic.find(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có món này trong cửa hàng."));
        GameProfile profile = ledger.profile(userId); // locked: two purchases at once cannot overspend
        if (owned.existsByUserIdAndItem(userId, item))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã có món này rồi.");
        if (profile.getCoins() < item.price())
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Chưa đủ xu: cần " + item.price() + " xu, bạn có " + profile.getCoins() + " xu.");
        profile.setCoins(profile.getCoins() - item.price());
        var row = new OwnedCosmetic();
        row.setUserId(userId);
        row.setItem(item);
        row.setPrice(item.price());
        row.setPurchasedAt(LocalDateTime.now());
        owned.save(row);
        wear(profile, item);
        cache.evict(userId);
        return view(userId, profile);
    }

    /** Wears an owned item; {@code code} null with a type takes that kind of item off. */
    @Transactional
    public Shop equip(String userId, String code, Cosmetic.Type removeType) {
        GameProfile profile = ledger.profile(userId);
        if (code == null) {
            if (removeType == Cosmetic.Type.FRAME) profile.setEquippedFrame(null);
            else profile.setEquippedTitle(null);
        } else {
            Cosmetic item = Cosmetic.find(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có món này."));
            if (!owned.existsByUserIdAndItem(userId, item))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn cần mua món này trước.");
            wear(profile, item);
        }
        cache.evict(userId);
        return view(userId, profile);
    }

    private static void wear(GameProfile profile, Cosmetic item) {
        if (item.type() == Cosmetic.Type.FRAME) profile.setEquippedFrame(item.name());
        else profile.setEquippedTitle(item.name());
    }

    private Shop view(String userId, GameProfile profile) {
        Set<Cosmetic> mine = EnumSet.noneOf(Cosmetic.class);
        for (var row : owned.findByUserId(userId)) mine.add(row.getItem());
        List<Item> items = new ArrayList<>();
        for (Cosmetic c : Cosmetic.values())
            items.add(new Item(c.name(), c.type().name(), c.title(), c.description(), c.price(), mine.contains(c),
                    c.name().equals(profile.getEquippedFrame()) || c.name().equals(profile.getEquippedTitle())));
        return new Shop(profile.getCoins(), profile.getEquippedFrame(), Cosmetic.titleOf(profile.getEquippedTitle()), items);
    }
}
