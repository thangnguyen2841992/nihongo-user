package com.thang.nihongo_user.gamification;

/** What earned experience points. */
public enum XpKind {
    CARD, WRONG_PRACTICE, LESSON, WORD_GAME, AI_LINE, AI_GOAL, AI_QUEST, QUEST, QUEST_BONUS, BOSS, DUEL, DUEL_WIN, SHADOWING, JOURNEY, DICTATION, KANJI_WRITE,
    /** A day kept by a streak freeze (0 XP). */
    FREEZE
}
