package de.electribesim.firmware

/** Display names; must match the C++ tables (audio-engine/src/Effects.cpp, Tables.cpp). */
object Tables {
    val IFX_NAMES = listOf(
        "Comp Soft", "Comp Hard", "Limiter", "Drive", "Overdrive", "Distortion", "Fuzz", "Hard Clip", "Fold Back",
        "Saturator", "Decimator", "Bit Crusher", "Lo-Fi", "LPF Sweep", "HPF Sweep", "BPF Sweep", "Notch Sweep",
        "Reso LPF", "Talk Filter", "Ring Mod", "Chorus", "Ensemble", "Flanger", "Phaser", "Tremolo", "Auto Pan",
        "Delay", "Ping Pong", "Tape Delay", "Room Reverb", "Hall Reverb", "Bass Boost", "Treble Boost",
        "Pitch Shifter", "Grain Shifter", "Pump", "Stereo Widener", "Rumble")

    val MFX_NAMES = listOf(
        "Delay", "BPM Delay", "Ping Pong", "Tape Delay", "Room Reverb", "Hall Reverb", "LPF", "HPF", "BPF",
        "Reso Filter", "Talk Filter", "Flanger", "Phaser", "Chorus", "Ring Mod", "Decimator", "Bit Crusher",
        "Distortion", "Beat Repeat", "Stutter", "Pitch Looper", "Grain Shifter", "Pitch Shifter", "Tape Stop",
        "Reverse", "Gater", "Pump", "Auto Pan", "Stereo Widener", "Compressor", "Lo-Fi", "Rumble")

    val MOD_NAMES: List<String> = buildList {
        val dest = listOf("Pitch", "Cutoff", "Amp", "Pan", "IFX")
        val shapes = listOf("Saw", "Sqr", "Tri", "S&H", "Rnd")
        for (ks in 0..1) for (d in dest) for (s in shapes) add("$d $s" + if (ks == 1) " KS" else "")
        for (d in dest) for (o in listOf("EG Dec", "EG Rise", "EG Saw")) add("$d $o")
        addAll(listOf("Cut+Amp Tri", "Cut+Pan S&H", "Pit+Cut Saw", "Cut+IFX Sqr", "Amp+Pan Tri", "Pit+Amp EG", "All Rnd"))
    }

    val SCALE_NAMES = listOf(
        "Chromatic", "Ionian", "Dorian", "Phrygian", "Lydian", "Mixolydian", "Aeolian", "Locrian", "Harmonic Minor",
        "Melodic Minor", "Major Blues", "Minor Blues", "Diminished", "Combination Dim", "Major Pentatonic",
        "Minor Pentatonic", "Raga Bhairav", "Raga Gamanasrama", "Raga Todi", "Spanish", "Gypsy", "Arabian", "Egyptian",
        "Hawaiian", "Bali Pelog", "Japanese Miyako", "Ryukyu", "Wholetone", "Minor 3rd", "Major 3rd", "4th Interval",
        "5th Interval", "Octave", "Hardtekk Minor", "Phrygian Dominant", "Hungarian Minor")

    val SCALES: List<IntArray> = listOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), intArrayOf(0, 2, 4, 5, 7, 9, 11), intArrayOf(0, 2, 3, 5, 7, 9, 10),
        intArrayOf(0, 1, 3, 5, 7, 8, 10), intArrayOf(0, 2, 4, 6, 7, 9, 11), intArrayOf(0, 2, 4, 5, 7, 9, 10),
        intArrayOf(0, 2, 3, 5, 7, 8, 10), intArrayOf(0, 1, 3, 5, 6, 8, 10), intArrayOf(0, 2, 3, 5, 7, 8, 11),
        intArrayOf(0, 2, 3, 5, 7, 9, 11), intArrayOf(0, 2, 3, 4, 7, 9), intArrayOf(0, 3, 5, 6, 7, 10),
        intArrayOf(0, 2, 3, 5, 6, 8, 9, 11), intArrayOf(0, 1, 3, 4, 6, 7, 9, 10), intArrayOf(0, 2, 4, 7, 9),
        intArrayOf(0, 3, 5, 7, 10), intArrayOf(0, 1, 4, 5, 7, 8, 11), intArrayOf(0, 1, 4, 6, 7, 9, 11),
        intArrayOf(0, 1, 3, 6, 7, 8, 11), intArrayOf(0, 1, 3, 4, 5, 7, 8, 10), intArrayOf(0, 2, 3, 6, 7, 8, 11),
        intArrayOf(0, 2, 4, 5, 6, 8, 10), intArrayOf(0, 2, 5, 7, 10), intArrayOf(0, 2, 3, 7, 9, 11),
        intArrayOf(0, 1, 3, 7, 8), intArrayOf(0, 1, 5, 7, 8), intArrayOf(0, 4, 5, 7, 11), intArrayOf(0, 2, 4, 6, 8, 10),
        intArrayOf(0, 3, 6, 9), intArrayOf(0, 4, 8), intArrayOf(0, 5, 10), intArrayOf(0, 7), intArrayOf(0),
        intArrayOf(0, 1, 3, 7, 8), intArrayOf(0, 1, 4, 5, 7, 8, 10), intArrayOf(0, 2, 3, 6, 7, 8, 11))

    val KEY_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun noteName(midi: Int) = "${KEY_NAMES[((midi % 12) + 12) % 12]}${midi / 12 - 1}"

    val GATE_ARP_NAMES: List<String> = buildList {
        for (d in listOf("16", "8", "32", "16T", "8T")) for (r in 1..10) add("Gate $d-${"%02d".format(r)}")
    }
}
