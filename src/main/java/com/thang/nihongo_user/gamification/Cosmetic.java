package com.thang.nihongo_user.gamification;

import java.util.Arrays;
import java.util.Optional;

/**
 * Items of the coin shop: avatar frames (drawn by the app around the learner's avatar) and titles (shown next to the
 * learner's name in leagues, duels and friend lists). They are only decoration.
 */
public enum Cosmetic {
    FRAME_SAKURA(Type.FRAME, "Khung hoa anh đào", "Viền hồng với cánh hoa sakura.", 300),
    FRAME_WAVE(Type.FRAME, "Khung sóng Kanagawa", "Viền xanh sóng biển.", 500),
    FRAME_FUJI(Type.FRAME, "Khung núi Phú Sĩ", "Viền xanh tím với đỉnh tuyết.", 600),
    FRAME_NINJA(Type.FRAME, "Khung ninja", "Viền đen bí ẩn.", 800),
    FRAME_GOLD(Type.FRAME, "Khung vàng hoàng gia", "Viền vàng lấp lánh.", 1500),
    TITLE_ROOKIE(Type.TITLE, "Tân binh chăm chỉ", "Danh hiệu cho người mới bắt đầu.", 100),
    TITLE_VOCAB(Type.TITLE, "Ninja từ vựng", "Danh hiệu cho người thuộc nhiều từ.", 400),
    TITLE_KANJI(Type.TITLE, "Thợ săn kanji", "Danh hiệu cho người mê chữ Hán.", 500),
    TITLE_PARTICLE(Type.TITLE, "Bậc thầy trợ từ", "Danh hiệu cho người không nhầm は và が.", 700),
    TITLE_TALKER(Type.TITLE, "Đại sứ hội thoại", "Danh hiệu cho người hay nói chuyện với AI.", 700),
    TITLE_SAMURAI(Type.TITLE, "Samurai tiếng Nhật", "Danh hiệu cao quý nhất cửa hàng.", 2000);

    public enum Type { FRAME, TITLE }

    private final Type type;
    private final String title;
    private final String description;
    private final int price;

    Cosmetic(Type type, String title, String description, int price) {
        this.type = type;
        this.title = title;
        this.description = description;
        this.price = price;
    }

    public Type type() { return type; }
    public String title() { return title; }
    public String description() { return description; }
    public int price() { return price; }

    public static Optional<Cosmetic> find(String code) {
        return Arrays.stream(values()).filter(c -> c.name().equals(code)).findFirst();
    }

    /** Display title of an equipped title code, or null. */
    public static String titleOf(String code) {
        return code == null ? null : find(code).filter(c -> c.type == Type.TITLE).map(Cosmetic::title).orElse(null);
    }
}
