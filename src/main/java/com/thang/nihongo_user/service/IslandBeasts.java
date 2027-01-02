package com.thang.nihongo_user.service;

import com.thang.nihongo_user.service.AiConversationScenarios.Scenario;

import java.util.List;
import java.util.Optional;

/**
 * The beasts that guard the islands of N3, one for each chapter of TRY! N3, and the stops of N4, one for two or three
 * lessons of Minna no Nihongo II. Everything a beast asks is taken from the lessons of its chapter: grammar and sentences
 * from the grammar bank, words from the deck of N4, whose units are the same lessons, or from
 * {@code try-n3-island-words.json}, which lists only words of those sentences, and a conversation about the chapter's topic.
 */
public final class IslandBeasts {
    private IslandBeasts() {}

    /** What a conversation with a beast needs: lines without a mistake, and different patterns of the chapter in them. */
    public static final int TALK_LINES = 4, TALK_PATTERNS = 3;
    private static final String MISSION = "Nói đúng ít nhất " + TALK_LINES + " câu, trong đó dùng từ " + TALK_PATTERNS + " mẫu ngữ pháp của ";

    /**
     * @param level  "N4" or "N3"
     * @param number of all levels together, kept in the learners' battles; in N3 the position of the chapter in the book,
     *               from 1, and also the {@code unit} of its words; in N4 from 101
     * @param from   first lesson of the chapter
     * @param kind   picture: turtle, dragon, octopus or eel in the sea; wolf, ape, serpent or eagle on land
     */
    public record Beast(String level, int number, int from, int to, String name, String kind, Scenario talk) {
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
                    "Người bạn đang bị cảm", "Người đến thăm"),

            stop(1, 26, 27, "Thanh Ngưu Sơn Lang", "wolf", "Mới chuyển tới khu phố", "bi-house-heart",
                    "The learner has just moved into a flat and asks a kind neighbour for help: where and when to put out the rubbish, what can "
                            + "be seen or heard from the flat, what was built near the station, and what each of them can do.",
                    "Cô hàng xóm tốt bụng", "Người mới chuyển tới"),
            stop(2, 28, 29, "Thất Sắc Linh Viên", "ape", "Để quên đồ trên tàu", "bi-bag-x",
                    "At the lost property office of a station, the learner reports a bag left on the train. The clerk asks what they were "
                            + "doing on the train, what the bag looks like, what is in it and whether anything is broken.",
                    "Nhân viên phòng đồ thất lạc", "Hành khách để quên túi"),
            stop(3, 30, 31, "Thần Thủ Độc Mãng", "serpent", "Chuẩn bị chuyến đi", "bi-suitcase",
                    "Two friends prepare a trip for the long holiday: what is already booked or written down, what to do beforehand, what is "
                            + "not done yet, and what each intends to do there.",
                    "Người bạn cùng đi du lịch", "Người lên kế hoạch chuyến đi"),
            stop(4, 32, 33, "Gia Nguyên Hắc Ưng", "eagle", "Đồng nghiệp lo cho sức khỏe", "bi-heart-pulse",
                    "At the office, a worried colleague sees that the learner looks tired. They talk about what the learner had better do, "
                            + "what may be wrong, what a sign on the wall means, and a message the boss left.",
                    "Đồng nghiệp hay quan tâm", "Người trông mệt mỏi"),
            stop(5, 34, 35, "Thái Nam Hỏa Lang", "wolf", "Nhờ bạn dạy nấu ăn", "bi-egg-fried",
                    "The learner teaches a friend to cook a dish from their own country: to do as shown, what to do after what, what to do if "
                            + "something is missing, and which shop is good for the ingredients.",
                    "Người bạn muốn học nấu món Việt", "Người dạy nấu ăn"),
            stop(6, 36, 37, "Hoàng Phong Cự Viên", "ape", "Thăm ngôi chùa cổ", "bi-bank",
                    "Two friends visit an old temple. They talk about when and by whom it was built and what it is made of, something "
                            + "unpleasant that was done to one of them on the way, and the habits they try to keep in order to speak Japanese well.",
                    "Người bạn thích lịch sử", "Người cùng đi tham quan"),
            stop(7, 38, 39, "Huyết Lân Cự Mãng", "serpent", "Xin lỗi vì đến muộn", "bi-alarm",
                    "The learner arrives late to meet a friend and explains why: the train, the traffic, something forgotten. The friend "
                            + "forgives them, and they talk about what they like or find hard to do.",
                    "Người bạn đã đợi khá lâu", "Người đến muộn"),
            stop(8, 40, 41, "Yểm Nguyệt Ngân Ưng", "eagle", "Chọn quà cho cô giáo", "bi-gift",
                    "Two classmates choose a present for their teacher, who helped them a lot: what the teacher did for them, whether she "
                            + "will like it, how many people will join, and trying things on or out in the shop.",
                    "Bạn cùng lớp", "Người rủ đi mua quà"),
            stop(9, 42, 43, "Yến Linh Tuyết Lang", "wolf", "Tiền thưởng dùng làm gì?", "bi-piggy-bank",
                    "Two colleagues have just got their bonus. They talk about what they save or spend it for, what a thing in a shop window "
                            + "is used for, how much time and money it takes, and how things look: tasty, expensive, about to rain.",
                    "Đồng nghiệp vừa nhận thưởng", "Người đang tính cách dùng tiền"),
            stop(10, 44, 45, "Kim Cổ Ma Viên", "ape", "Đổi đồ ở cửa hàng", "bi-bag-check",
                    "In a clothes shop, the learner brings back something bought last week: it is too big or hard to walk in, or broke although "
                            + "it is new. The clerk offers to change it, and explains what to do in case of another problem.",
                    "Nhân viên cửa hàng", "Khách muốn đổi đồ"),
            stop(11, 46, 47, "Thạch Giáp Cự Mãng", "serpent", "Chuyện lạ nhà bên", "bi-ear",
                    "Two neighbours hear strange sounds and smell something from the flat next door. They guess what is happening, tell what "
                            + "they heard from others, and what the people there have just done or should be doing now.",
                    "Hàng xóm tò mò", "Người sống cạnh căn hộ đó"),
            stop(12, 48, 50, "Thủ Trận Lôi Ưng", "eagle", "Xin phép trưởng phòng", "bi-person-workspace",
                    "At a company, in polite, honorific and humble Japanese: the learner asks the department head for permission to leave "
                            + "early or take a day off, and they talk about a guest who arrives today and whom the learner will look after.",
                    "Trưởng phòng", "Nhân viên"));

    private static Beast beast(int number, int from, int to, String name, String kind, String title, String icon, String setting,
                               String aiRole, String learnerRole) {
        return new Beast("N3", number, from, to, name, kind, new Scenario("ISLE_" + number, title, icon, setting, aiRole, learnerRole, MISSION + "đảo."));
    }

    /** @param stop position on the map of N4, from 1 */
    private static Beast stop(int stop, int from, int to, String name, String kind, String title, String icon, String setting,
                              String aiRole, String learnerRole) {
        int number = 100 + stop;
        return new Beast("N4", number, from, to, name, kind, new Scenario("ISLE_" + number, title, icon, setting, aiRole, learnerRole, MISSION + "chặng."));
    }

    /** The beasts of a level, in the order of its lessons. */
    public static List<Beast> of(String level) {
        return ALL.stream().filter(beast -> beast.level().equals(level)).toList();
    }

    public static Optional<Beast> number(int number) {
        return ALL.stream().filter(beast -> beast.number() == number).findFirst();
    }

    /** The beast of the chapter that has this lesson. */
    public static Optional<Beast> ofLesson(String level, Integer unit) {
        return of(level).stream().filter(beast -> unit != null && beast.teaches(unit)).findFirst();
    }

    /** The beast whose conversation this scenario is; empty for the scenes everyone can choose. */
    public static Optional<Beast> ofTalk(String scenario) {
        return ALL.stream().filter(beast -> beast.talk().id().equals(scenario)).findFirst();
    }
}
