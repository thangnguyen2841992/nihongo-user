package com.thang.nihongo_user.service;

import java.util.List;
import java.util.Optional;

/** Composition topics (作文) the learner can write about. Titles and descriptions are shown in Vietnamese. */
public final class WritingTopics {
    private WritingTopics() {}

    /** @param brief what to write about, in English, for the prompt */
    public record Topic(String id, String title, String icon, String description, String brief) {}

    public static final String CUSTOM = "CUSTOM";

    public static final List<Topic> ALL = List.of(
            new Topic("SELF_INTRO", "Giới thiệu bản thân", "bi-person-badge",
                    "Tên, quê quán, công việc hoặc việc học, sở thích, lý do học tiếng Nhật.",
                    "Introduce yourself: name, hometown, job or studies, hobbies, why you study Japanese."),
            new Topic("WEEKEND", "Cuối tuần của tôi", "bi-calendar-week",
                    "Cuối tuần vừa rồi bạn đã làm gì, đi đâu, với ai, cảm thấy thế nào.",
                    "What you did last weekend: where you went, with whom, and how you felt."),
            new Topic("FAMILY", "Gia đình tôi", "bi-house-heart",
                    "Giới thiệu các thành viên, công việc, tính cách và kỷ niệm với gia đình.",
                    "Your family: members, their jobs and personalities, a memory with them."),
            new Topic("HOMETOWN", "Quê hương / thành phố của tôi", "bi-geo-alt",
                    "Nơi bạn sống có gì nổi tiếng, món ăn, thời tiết, điều bạn thích hoặc không thích.",
                    "Your hometown or city: what it is famous for, food, weather, what you like or dislike about it."),
            new Topic("HOBBY", "Sở thích của tôi", "bi-music-note-beamed",
                    "Bạn thích làm gì lúc rảnh, bắt đầu từ khi nào, vì sao thích.",
                    "Your hobby: what you do in your free time, since when, and why you like it."),
            new Topic("DAILY", "Một ngày của tôi", "bi-clock",
                    "Lịch sinh hoạt một ngày bình thường từ sáng đến tối.",
                    "A normal day of yours from morning to night."),
            new Topic("TRIP", "Một chuyến đi đáng nhớ", "bi-airplane",
                    "Bạn đã đi đâu, làm gì, có chuyện gì thú vị hoặc khó khăn.",
                    "A memorable trip: where you went, what you did, something fun or difficult that happened."),
            new Topic("FOOD", "Món ăn yêu thích", "bi-egg-fried",
                    "Giới thiệu một món ăn: vị thế nào, cách làm, ăn ở đâu, vì sao thích.",
                    "Your favourite food: how it tastes, how it is made, where you eat it, why you like it."),
            new Topic("FUTURE", "Ước mơ và kế hoạch", "bi-stars",
                    "Bạn muốn làm gì trong tương lai, kế hoạch học tiếng Nhật hoặc làm việc ở Nhật.",
                    "Your dream and plans for the future, e.g. studying Japanese or working in Japan."),
            new Topic("THANKS", "Thư cảm ơn", "bi-envelope-heart",
                    "Viết thư/email cảm ơn thầy cô, đồng nghiệp hoặc gia đình host người Nhật.",
                    "A thank-you letter or email to a teacher, colleague or Japanese host family, in polite style."));

    public static Optional<Topic> find(String id) {
        return ALL.stream().filter(topic -> topic.id().equals(id)).findFirst();
    }
}
