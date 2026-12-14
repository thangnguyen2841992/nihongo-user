package com.thang.nihongo_user.gamification;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.*;

/**
 * Seasonal events: during an event every XP reward is doubled, and earning {@link #BADGE_XP} XP inside the event's
 * days gives its badge. Dates are fixed in code (Tết follows the lunar calendar, so its days are listed per year).
 */
public final class SeasonalEvents {
    private SeasonalEvents() {}

    public static final int MULTIPLIER = 2;
    public static final int BADGE_XP = 200;

    public record Event(String code, String title, String icon, String description, LocalDate start, LocalDate end,
                        Badge badge) {
        boolean covers(LocalDate day) {
            return !day.isBefore(start) && !day.isAfter(end);
        }
    }

    /** First day of Tết (lunar new year) by year. */
    static final Map<Integer, LocalDate> TET = Map.of(
            2026, LocalDate.of(2026, 2, 17), 2027, LocalDate.of(2027, 2, 6), 2028, LocalDate.of(2028, 1, 26),
            2029, LocalDate.of(2029, 2, 13), 2030, LocalDate.of(2030, 2, 3));

    /** Events of one year (the New Year event starting in that year's December). */
    static List<Event> ofYear(int year) {
        List<Event> events = new ArrayList<>();
        LocalDate tet = TET.get(year);
        if (tet != null)
            events.add(new Event("TET", "Tết Nguyên Đán", "bi-flower2",
                    "Ăn Tết, học tiếng Nhật: mọi XP được nhân đôi.", tet.minusDays(3), tet.plusDays(5), Badge.EVENT_TET));
        events.add(new Event("HANAMI", "Mùa hoa anh đào (Hanami)", "bi-flower1",
                "Hoa anh đào nở: nhân đôi XP khi học trong mùa hanami.", MonthDay.of(3, 25).atYear(year),
                MonthDay.of(4, 10).atYear(year), Badge.EVENT_HANAMI));
        events.add(new Event("TANABATA", "Lễ Thất Tịch (Tanabata)", "bi-stars",
                "Treo điều ước lên cành trúc và nhân đôi XP suốt tuần lễ Tanabata.", MonthDay.of(7, 1).atYear(year),
                MonthDay.of(7, 7).atYear(year), Badge.EVENT_TANABATA));
        events.add(new Event("MOMIJI", "Mùa lá đỏ (Momiji)", "bi-tree",
                "Lá phong chuyển đỏ: XP nhân đôi trong mùa momiji.", MonthDay.of(11, 10).atYear(year),
                MonthDay.of(11, 24).atYear(year), Badge.EVENT_MOMIJI));
        events.add(new Event("SHOGATSU", "Năm mới Nhật Bản (Shōgatsu)", "bi-sun",
                "Chào năm mới kiểu Nhật: XP nhân đôi từ 29/12 đến 3/1.", LocalDate.of(year, 12, 29),
                LocalDate.of(year + 1, 1, 3), Badge.EVENT_SHOGATSU));
        return events;
    }

    /** The event running on a day, if any. */
    public static Optional<Event> on(LocalDate day) {
        for (int year = day.getYear() - 1; year <= day.getYear(); year++)
            for (Event event : ofYear(year)) if (event.covers(day)) return Optional.of(event);
        return Optional.empty();
    }

    /** The next event starting after a day. */
    public static Optional<Event> next(LocalDate day) {
        return java.util.stream.IntStream.rangeClosed(day.getYear(), day.getYear() + 1).boxed()
                .flatMap(year -> ofYear(year).stream()).filter(e -> e.start().isAfter(day))
                .min(Comparator.comparing(Event::start));
    }

    /** XP multiplier of a day. */
    public static int multiplier(LocalDate day) {
        return on(day).isPresent() ? MULTIPLIER : 1;
    }
}
