package com.thang.nihongo_user.service;

import com.thang.nihongo_user.service.AiConversationScenarios.Scenario;

import java.util.List;
import java.util.Optional;

/**
 * The beasts that guard the islands of N3, one for each chapter of TRY! N3. Everything a beast asks is taken from the
 * lessons of its chapter: grammar and sentences from the grammar bank, words from {@code try-n3-island-words.json},
 * which lists only words of those sentences, and a conversation about the chapter's topic.
 */
public final class IslandBeasts {
    private IslandBeasts() {}

    /** What a conversation with a beast needs: lines without a mistake, and different patterns of the chapter in them. */
    public static final int TALK_LINES = 4, TALK_PATTERNS = 3;
    private static final String MISSION = "Nói đúng ít nhất " + TALK_LINES + " câu, trong đó dùng từ " + TALK_PATTERNS + " mẫu ngữ pháp của đảo.";

    /**
     * @param number position of the chapter in the book, from 1; also the {@code unit} of its words
     * @param from   first lesson of the chapter
     * @param kind   picture: turtle, dragon, octopus or eel
     */
    public record Beast(int number, int from, int to, String name, String kind, Scenario talk) {
        boolean teaches(int unit) { return unit >= from && unit <= to; }
    }

    public static final List<Beast> ALL = List.of(
            beast(1, 1, 2, "Thiết Giáp Huyền Quy", "turtle", "Kể chuyện leo núi", "bi-triangle",
                    "The day after the learner's first climb of Mt. Fuji, a Japanese friend who wants to climb it too asks how it was: "
                            + "the weather, the hardest moment, what the guide told them to bring.",
                    "Bạn người Nhật muốn leo núi Phú Sĩ", "Người vừa leo núi về"),
            beast(2, 3, 4, "Bạch Sa Giao Long", "dragon", "Chú cún mới nuôi", "bi-heart",
                    "Two neighbours walk their dogs in the park and talk about their pets: the dog's name, its habits, funny or naughty "
                            + "things it did, and what their parents made them promise.",
                    "Hàng xóm dắt chó đi dạo", "Người mới nuôi một chú cún"),
            beast(3, 5, 6, "Thanh Trảo Bát Túc", "octopus", "Hỏi về nông trại thành phố", "bi-flower1",
                    "On the phone, the learner asks the office of a city farm about renting a plot: how to apply, the fee for each plot, "
                            + "the lottery when there are many applicants, and the events.",
                    "Nhân viên văn phòng nông trại", "Người muốn thuê mảnh vườn"),
            beast(4, 7, 8, "Kỳ Uyên Lôi Man", "eel", "Trước hội thi bơi", "bi-water",
                    "Two close friends chat casually (plain Japanese) the day before a swimming competition: practice, the start time they "
                            + "forgot, who will win, and what they regret not doing.",
                    "Bạn thân trong đội bơi", "Người sắp thi bơi"),
            beast(5, 9, 10, "Hàn Nguyệt Cổ Quy", "turtle", "Cùng nấu một món", "bi-egg-fried",
                    "In a shared kitchen, the learner and a housemate cook together. They talk about the recipe, what to use instead of a "
                            + "missing ingredient, and compare it with the dish of a restaurant.",
                    "Bạn cùng nhà đang học nấu ăn", "Người hướng dẫn nấu món ăn"),
            beast(6, 11, 12, "Xích Diễm Giao Long", "dragon", "Bảo vệ thiên nhiên", "bi-tree",
                    "A volunteer of a nature group interviews the learner about the nature of their home town: its seasons, what is being "
                            + "lost and why, and what people should do.",
                    "Tình nguyện viên nhóm bảo vệ thiên nhiên", "Người được phỏng vấn"),
            beast(7, 13, 14, "Mê Vụ Bát Trảo", "octopus", "Tìm nhà thuê", "bi-house-door",
                    "At a real estate office, the learner looks for a flat. The agent asks about budget, place and time to the station, "
                            + "and suggests flats to see.",
                    "Nhân viên bất động sản", "Khách tìm nhà thuê"),
            beast(8, 15, 15, "Lôi Minh Điện Man", "eel", "Phỏng vấn xin việc", "bi-briefcase",
                    "A formal job interview at a Japanese design company, in honorific and humble Japanese. The interviewer greets the "
                            + "applicant, asks who introduced them, and wants to see their work.",
                    "Người phỏng vấn", "Ứng viên"),
            beast(9, 16, 17, "Huyền Băng Cự Quy", "turtle", "Rủ nhau ngắm hoa", "bi-flower2",
                    "Two colleagues talk at work about going to see the cherry blossoms before they fall: when to go, unfinished work, and "
                            + "how people in each country enjoy it.",
                    "Đồng nghiệp người Nhật", "Người rủ đi ngắm hoa"),
            beast(10, 18, 19, "Tinh Vẫn Hắc Long", "dragon", "Ước mơ và công việc", "bi-stars",
                    "A worried parent and their child talk about the child's wish to become an actor instead of taking an ordinary job.",
                    "Bố (hoặc mẹ) hay lo lắng", "Người con muốn theo nghề kịch"),
            beast(11, 20, 21, "Thiên Nhai Hải Yêu", "octopus", "Thăm bạn bị ốm", "bi-thermometer-half",
                    "The learner visits a friend who has a bad cold. The flat is a mess, the friend worries about missing practice, and the "
                            + "learner offers help on the way to the shops. Casual Japanese is fine.",
                    "Người bạn đang bị cảm", "Người đến thăm"));

    private static Beast beast(int number, int from, int to, String name, String kind, String title, String icon, String setting,
                               String aiRole, String learnerRole) {
        return new Beast(number, from, to, name, kind, new Scenario("ISLE_" + number, title, icon, setting, aiRole, learnerRole, MISSION));
    }

    public static Optional<Beast> number(int number) {
        return ALL.stream().filter(beast -> beast.number() == number).findFirst();
    }

    /** The beast of the chapter that has this lesson. */
    public static Optional<Beast> ofLesson(Integer unit) {
        return ALL.stream().filter(beast -> unit != null && beast.teaches(unit)).findFirst();
    }

    /** The beast whose conversation this scenario is; empty for the scenes everyone can choose. */
    public static Optional<Beast> ofTalk(String scenario) {
        return ALL.stream().filter(beast -> beast.talk().id().equals(scenario)).findFirst();
    }
}
