package de.electribesim.firmware

/** Command codes of e2::CmdType (audio-engine/include/e2/Engine.h); checked by NativeEngineTest. */
object EngineCommands {
    const val C_PLAY = 0; const val C_STOP = 1; const val C_SET_TEMPO = 2; const val C_SET_PARAM = 3
    const val C_SET_STEP = 4; const val C_CLEAR_STEP = 5; const val C_NOTE_ON = 6; const val C_NOTE_OFF = 7
    const val C_ALL_NOTES_OFF = 8; const val C_SELECT_PATTERN = 9; const val C_COMMIT_STAGED = 10
    const val C_SET_MUTE = 11; const val C_SET_SOLO = 12; const val C_MFX_TOUCH = 13; const val C_MFX_TYPE = 14
    const val C_MFX_HOLD = 15; const val C_MFX_ON = 16; const val C_SET_MOTION = 17; const val C_CLEAR_MOTION = 18
    const val C_SET_PATTERN_VALUE = 19; const val C_MASTER_VOLUME = 20; const val C_PLAY_SONG = 21
    const val C_SET_POLY_LIMIT = 22; const val C_PREVIEW = 23; const val C_TOUCH_KEY = 24; const val C_SET_TOUCH_MODE = 25
    const val C_SET_CHAIN_ENABLED = 26; const val C_RESET_MOTION_OVERRIDES = 27; const val C_JUMP_STEP = 28

    val NAMES = listOf("C_PLAY", "C_STOP", "C_SET_TEMPO", "C_SET_PARAM", "C_SET_STEP", "C_CLEAR_STEP", "C_NOTE_ON",
        "C_NOTE_OFF", "C_ALL_NOTES_OFF", "C_SELECT_PATTERN", "C_COMMIT_STAGED", "C_SET_MUTE", "C_SET_SOLO", "C_MFX_TOUCH",
        "C_MFX_TYPE", "C_MFX_HOLD", "C_MFX_ON", "C_SET_MOTION", "C_CLEAR_MOTION", "C_SET_PATTERN_VALUE", "C_MASTER_VOLUME",
        "C_PLAY_SONG", "C_SET_POLY_LIMIT", "C_PREVIEW", "C_TOUCH_KEY", "C_SET_TOUCH_MODE", "C_SET_CHAIN_ENABLED",
        "C_RESET_MOTION_OVERRIDES", "C_JUMP_STEP")
}
