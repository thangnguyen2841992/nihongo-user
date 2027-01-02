package com.thang.nihongo_user.gamification;

import java.util.Arrays;
import java.util.List;

/**
 * A level studied from a map: its lessons are the stops, each guarded by a beast, and a closing test waits after the last.
 * Like Hàn Lập, the learner crosses Thiên Nam (N4) and leaves it through the old teleport array, which leads to Loạn Tinh Hải (N3).
 */
public enum Region {
    /** Twelve stops of two or three lessons of Minna no Nihongo II. Open to everyone with the course. */
    THIEN_NAM(Realm.TRUC_CO, null, Trial.Type.TELEPORT, Cultivation.Reason.TELEPORT, "Thiên Nam", "chặng", "khởi động truyền tống trận",
            "Cổ truyền tống trận", "Khởi động cổ truyền tống trận ở Thiên Nam",
            List.of("Thanh Ngưu Trấn", "Thất Huyền Môn", "Thần Thủ Cốc", "Gia Nguyên Thành", "Thái Nam Cốc", "Hoàng Phong Cốc",
                    "Huyết Sắc Cấm Địa", "Yểm Nguyệt Tông", "Yến Linh Bảo", "Kim Cổ Nguyên", "Linh Thạch Khoáng", "Cổ Truyền Tống Trận")),
    /** One island for each chapter of TRY! N3. */
    LOAN_TINH_HAI(Realm.KET_DAN, Realm.TRUC_CO, Trial.Type.SECLUSION, Cultivation.Reason.SECLUSION, "Loạn Tinh Hải", "đảo", "bế quan",
            "Bế quan", "Bế quan ở cuối Loạn Tinh Hải", StarSeaIslands.NAMES);

    private final Realm realm, entry;
    private final Trial.Type closing;
    private final Cultivation.Reason reason;
    private final String title, stop, purpose, test, study;
    private final List<String> stops;

    Region(Realm realm, Realm entry, Trial.Type closing, Cultivation.Reason reason, String title, String stop, String purpose, String test,
           String study, List<String> stops) {
        this.realm = realm; this.entry = entry; this.closing = closing; this.reason = reason; this.title = title; this.stop = stop;
        this.purpose = purpose; this.test = test; this.study = study; this.stops = stops;
    }

    /** The realm of its level, which the closing test opens. */
    public Realm realm() { return realm; }
    public long levelId() { return realm.levelId(); }
    public String level() { return realm.level(); }
    /** The realm its lessons wait for; null when they wait for none. */
    public Realm entry() { return entry; }
    public Trial.Type closing() { return closing; }
    Cultivation.Reason reason() { return reason; }
    public String title() { return title; }
    /** What one place of it is called: "đảo" or "chặng". */
    public String stop() { return stop; }
    /** What the closing test does, as in "cần … để …". */
    String purpose() { return purpose; }
    /** Name of the closing test. */
    String test() { return test; }
    /** Name of the closing test among the parts of the level's study. */
    String study() { return study; }
    /** Names of its places, in order. */
    public List<String> stops() { return stops; }

    /** The region of a level, or null for a level studied from its books. */
    public static Region of(Long levelId) {
        return Arrays.stream(values()).filter(region -> levelId != null && region.levelId() == levelId).findFirst().orElse(null);
    }

    static Region of(Realm realm) { return of(realm.levelId()); }

    /** The region a closing test belongs to, or null for another test. */
    static Region closedBy(Trial.Type type) {
        return Arrays.stream(values()).filter(region -> region.closing == type).findFirst().orElse(null);
    }

    /** The region of a beast's level. */
    static Region ofLevel(String level) {
        return Arrays.stream(values()).filter(region -> region.level().equals(level)).findFirst().orElseThrow();
    }
}
