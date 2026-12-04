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
                           String mission) {}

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
            new Scenario(FREE, "Trò chuyện tự do", "bi-chat-dots",
                    "A friendly free conversation about daily life, hobbies, studying Japanese or any topic the learner brings up.",
                    "Bạn trò chuyện người Nhật", "Bạn", ""));

    public static Optional<Scenario> find(String id) {
        return ALL.stream().filter(scenario -> scenario.id().equals(id)).findFirst();
    }
}
