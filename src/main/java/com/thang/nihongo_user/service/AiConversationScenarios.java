package com.thang.nihongo_user.service;

import java.util.List;
import java.util.Optional;

/** Everyday scenes the learner can role-play with the AI. Titles and missions are shown to the learner in Vietnamese. */
public final class AiConversationScenarios {
    private AiConversationScenarios() {}

    /**
     * @param setting     the scene, in English, for the prompt
     * @param aiRole      who the AI plays (Vietnamese, shown to the learner)
     * @param learnerRole who the learner plays (Vietnamese)
     * @param mission     what the learner should get done (Vietnamese); empty for free talk
     */
    public record Scenario(String id, String title, String icon, String setting, String aiRole, String learnerRole,
                           String mission, boolean quest, String secret) {
        /** An everyday scene: the mission is shown to the learner and nothing is hidden. */
        public Scenario(String id, String title, String icon, String setting, String aiRole, String learnerRole,
                        String mission) {
            this(id, title, icon, setting, aiRole, learnerRole, mission, false, "");
        }
    }

    /**
     * A mystery quest: the AI knows a secret (in English, never shown to the learner) and gives clues only when the
     * learner asks for them in Japanese. The mission is solved when the learner states the answer.
     */
    static Scenario quest(String id, String title, String icon, String setting, String aiRole, String learnerRole,
                          String mission, String secret) {
        return new Scenario(id, title, icon, setting, aiRole, learnerRole, mission, true, secret);
    }

    public static final String FREE = "FREE";

    public static final List<Scenario> ALL = List.of(
            new Scenario("SELF_INTRO", "Làm quen bạn mới", "bi-people",
                    "Two people meet for the first time at a Japanese language exchange party and get to know each other.",
                    "Người Nhật mới quen ở buổi giao lưu", "Bạn",
                    "Giới thiệu bản thân (tên, quê, công việc/học tập, sở thích) và hỏi lại đối phương ít nhất 1 câu."),
            new Scenario("ASK_WAY", "Hỏi đường", "bi-signpost-split",
                    "On a street in Tokyo, a lost visitor asks a passer-by how to get to the nearest train station.",
                    "Người đi đường", "Người đang bị lạc",
                    "Hỏi được đường đến ga gần nhất và xác nhận lại đường đi."),
            new Scenario("KONBINI", "Mua đồ ở konbini", "bi-shop",
                    "At a Japanese convenience store checkout. The clerk asks the usual questions (bag, heating the bento, chopsticks, payment).",
                    "Nhân viên cửa hàng tiện lợi", "Khách hàng",
                    "Mua một hộp cơm, trả lời các câu hỏi của nhân viên và thanh toán."),
            new Scenario("RESTAURANT", "Gọi món ở nhà hàng", "bi-cup-hot",
                    "At a small Japanese restaurant. The waiter takes the order and answers questions about the menu.",
                    "Nhân viên phục vụ", "Khách",
                    "Hỏi món gợi ý, gọi món và đồ uống, cuối cùng xin thanh toán."),
            new Scenario("DOCTOR", "Khám bệnh", "bi-heart-pulse",
                    "At a clinic reception and consultation. The doctor asks about symptoms.",
                    "Bác sĩ", "Bệnh nhân",
                    "Nói được triệu chứng (đau ở đâu, từ khi nào) và hiểu lời dặn của bác sĩ."),
            new Scenario("PART_TIME", "Phỏng vấn làm thêm", "bi-briefcase",
                    "A job interview for a part-time job at a cafe. The manager interviews the applicant.",
                    "Quản lý quán cà phê", "Người xin việc",
                    "Trả lời câu hỏi phỏng vấn (bản thân, lý do, thời gian có thể làm) và hỏi lại 1 điều về công việc."),
            new Scenario("DAY_OFF", "Xin nghỉ làm", "bi-calendar-x",
                    "At a Japanese workplace, an employee asks the boss for a day off next week.",
                    "Cấp trên ở công ty", "Nhân viên",
                    "Xin nghỉ một ngày một cách lịch sự, nêu lý do và cách xử lý công việc."),
            new Scenario("SHOPPING", "Mua quần áo", "bi-bag",
                    "In a clothing store. The customer looks for a jacket, asks about size, color and price, and tries it on.",
                    "Nhân viên bán hàng", "Khách hàng",
                    "Hỏi cỡ, màu, giá, xin mặc thử rồi quyết định mua hay không."),
            new Scenario("HOTEL", "Nhận phòng khách sạn", "bi-building",
                    "At a hotel front desk in Kyoto. The guest checks in.",
                    "Lễ tân khách sạn", "Khách",
                    "Nhận phòng, hỏi giờ ăn sáng và nhờ giữ hành lý."),
            new Scenario("WEEKEND", "Rủ bạn đi chơi", "bi-calendar-heart",
                    "Two friends chat casually about plans for the weekend. Casual (plain) Japanese is fine.",
                    "Bạn thân người Nhật", "Bạn",
                    "Rủ bạn đi chơi cuối tuần, thống nhất được nơi đi và giờ hẹn."),
            quest("MYSTERY_CAKE", "Ai đã ăn bánh?", "bi-search",
                    "At a Japanese share house, the cake in the fridge has disappeared. The housemate in the scene knows "
                            + "what happened and talks with the learner, who plays a detective.",
                    "Bạn cùng nhà (biết manh mối)", "Thám tử",
                    "Hỏi bằng tiếng Nhật để tìm ra ai đã ăn bánh và vì sao, rồi nói ra kết luận của bạn.",
                    "Kenta, the youngest housemate, ate the cake at 2 a.m. because he came home hungry from his part-time "
                            + "job. Clues you may reveal one at a time, only when asked about them: there were crumbs on "
                            + "the stairs to the second floor; someone came home very late last night; the person works "
                            + "at a ramen shop until midnight; Kenta's room is on the second floor. Do not name Kenta "
                            + "unless the learner guesses him."),
            quest("LOST_ITEM", "Đồ thất lạc ở nhà ga", "bi-backpack",
                    "At the lost-and-found counter of a big Tokyo station. Many items were handed in today.",
                    "Nhân viên quầy đồ thất lạc", "Người làm mất đồ",
                    "Mô tả món đồ bạn làm mất (màu, kích thước, bên trong có gì, mất ở đâu, lúc nào) để nhân viên "
                            + "tìm ra và cho biết bạn nhận lại ở đâu.",
                    "The learner lost a small blue backpack with a Japanese textbook and a water bottle inside, on the "
                            + "Yamanote line around 9 a.m. It was handed in and is kept at the office next to the north "
                            + "exit. Only confirm you found it after the learner has described at least three details "
                            + "(color, size, contents, line or time); then tell them where to pick it up."),
            quest("SECRET_GIFT", "Đoán món quà bí mật", "bi-gift",
                    "Two friends chat. The friend has bought a birthday present for the learner and plays a guessing "
                            + "game: the learner may ask yes/no questions in Japanese.",
                    "Bạn thân giữ bí mật món quà", "Bạn",
                    "Đặt câu hỏi có/không bằng tiếng Nhật để đoán ra món quà là gì.",
                    "The present is a furoshiki (Japanese wrapping cloth) with a cat pattern. Answer the learner's "
                            + "yes/no questions honestly but briefly; it is made of cloth, it is square, you can use it "
                            + "to wrap or carry things, it is traditional Japanese, it has animals on it. Never say the "
                            + "word ふろしき before the learner guesses it."),
            new Scenario(FREE, "Trò chuyện tự do", "bi-chat-dots",
                    "A friendly free conversation about daily life, hobbies, studying Japanese or any topic the learner brings up.",
                    "Bạn trò chuyện người Nhật", "Bạn", ""));

    public static Optional<Scenario> find(String id) {
        return ALL.stream().filter(scenario -> scenario.id().equals(id)).findFirst()
                .or(() -> IslandBeasts.ofTalk(id).map(IslandBeasts.Beast::talk));
    }
}
