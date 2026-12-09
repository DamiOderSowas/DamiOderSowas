package de.electribesim.firmware

/** Test double of the audio engine: records commands and simulates the transport. */
class RecordingEngine : EngineBridge {
    val log = ArrayList<String>()
    var playing = false
    var step = 0
    var fraction = 0f
    var pattern = 0
    var pendingPattern = -1
    val loaded = HashMap<Int, PatternData>()
    val params = HashMap<Pair<Int, Param>, Int>()
    val notesOn = HashSet<Pair<Int, Int>>()
    val mutes = BooleanArray(16)
    var curTempo = 0.0
    var curTouchMode = 0
    var chain = false
    var curPoly = 24

    /** simulate the sequencer reaching the end of the pattern */
    fun patternEnd() { if (pendingPattern >= 0) { pattern = pendingPattern; pendingPattern = -1 }; step = 0 }

    override fun play() { playing = true; step = 0; log += "play" }
    override fun stop() { playing = false; log += "stop" }
    override fun setTempo(bpm: Double) { curTempo = bpm; log += "tempo $bpm" }
    override fun setParam(part: Int, param: Param, value: Int) { params[part to param] = value; log += "param $part ${param.key} $value" }
    override fun setStep(part: Int, step: Int, data: StepData) { log += "step $part $step ${data.on}" }
    override fun noteOn(part: Int, note: Int, velocity: Int) { notesOn += part to note; log += "on $part $note $velocity" }
    override fun noteOff(part: Int, note: Int) { notesOn -= part to note; log += "off $part $note" }
    override fun allNotesOff() { notesOn.clear(); log += "alloff" }
    override fun selectPattern(slot: Int, immediate: Boolean) { if (immediate) pattern = slot else pendingPattern = slot; log += "select $slot $immediate" }
    override fun loadPattern(slot: Int, pattern: PatternData) { loaded[slot] = pattern.copy() }
    override fun setMute(part: Int, muted: Boolean) { mutes[part] = muted }
    override fun setSolo(part: Int) { log += "solo $part" }
    override fun mfxTouch(x: Float, y: Float, down: Boolean) { log += "mfx $down" }
    override fun setMfxType(type: Int) { log += "mfxType $type" }
    override fun setMfxHold(on: Boolean) { log += "mfxHold $on" }
    override fun setMotion(lane: Int, part: Int, param: Param, step: Int, value: Int) { log += "motion $lane $part ${param.key} $step $value" }
    override fun clearMotion(part: Int, param: Param?) { log += "clearMotion $part ${param?.key}" }
    override fun setPatternValue(field: PatternField, value: Int) { log += "pv $field $value" }
    override fun setMasterVolume(v: Float) { log += "vol $v" }
    override fun touchKey(part: Int, x: Float, y: Float, down: Boolean) { log += "touchKey $part $down" }
    override fun setTouchMode(mode: Int) { curTouchMode = mode }
    override fun setChainEnabled(on: Boolean) { chain = on }
    override fun jumpToStep(step: Int) { this.step = step; log += "jump $step" }
    override fun setPolyphony(voices: Int) { curPoly = voices }
    override fun currentStep() = step
    override fun stepFraction() = fraction
    override fun isPlaying() = playing
    override fun currentPattern() = pattern
    override fun partTriggerCount(part: Int) = 0
    override fun partPeak(part: Int) = 0f
}
