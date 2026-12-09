package de.electribesim.firmware

import de.electribesim.hardware.ControlId
import de.electribesim.hardware.LedColor
import kotlin.test.*

class FirmwareTest {
    private var now = 1_000L
    private val eng = RecordingEngine()
    private val fw = Firmware(Project(), eng) { now }

    private fun tap(id: ControlId) = fw.tap(id)
    private fun shiftTap(id: ControlId) { fw.press(ControlId.SHIFT); fw.tap(id); fw.release(ControlId.SHIFT) }
    private fun pad(i: Int) = fw.tap(ControlId.pad(i))

    @Test fun startsInTriggerModeOnPattern1() {
        assertEquals(PadMode.TRIGGER, fw.padMode)
        assertEquals(0, fw.slot)
        assertTrue(fw.lcd().header.startsWith("P001"))
        assertEquals(LedColor.RED, fw.led(ControlId.TRIGGER).color)
    }

    @Test fun triggerPadPlaysAndSelectsPart() {
        fw.press(ControlId.PAD5)
        assertTrue(4 to 60 in eng.notesOn)
        assertEquals(4, fw.part)
        fw.release(ControlId.PAD5)
        assertFalse(4 to 60 in eng.notesOn)
    }

    @Test fun shiftPadSelectsSilently() {
        shiftTap(ControlId.PAD3)
        assertEquals(2, fw.part)
        assertTrue(eng.log.none { it.startsWith("on ") })
    }

    @Test fun partButtonsWrapAround() {
        tap(ControlId.PART_PREV); assertEquals(15, fw.part)
        tap(ControlId.PART_NEXT); assertEquals(0, fw.part)
    }

    @Test fun sequencerTogglesStepsOfSelectedBar() {
        fw.selectPart(0)
        tap(ControlId.SEQUENCER)
        listOf(0, 4, 8, 12).forEach { pad(it) }
        assertEquals(listOf(0, 4, 8, 12), (0 until 64).filter { fw.pattern.parts[0].steps[it].on })
        pad(4)
        assertFalse(fw.pattern.parts[0].steps[4].on)
        assertTrue(fw.dirty)
        // bar 2 only exists with length >= 2
        tap(ControlId.BAR2); assertEquals(0, fw.bar)
        shiftTap(ControlId.BAR2); assertEquals(2, fw.pattern.length); assertEquals(1, fw.bar)
        pad(0); assertTrue(fw.pattern.parts[0].steps[16].on)
    }

    @Test fun knobsChangeParamsOfCurrentPart() {
        fw.selectPart(2)
        fw.turn(ControlId.FILTER, -40)
        assertEquals(87, fw.pattern.parts[2][Param.CUTOFF])
        assertEquals(87, eng.params[2 to Param.CUTOFF])
        fw.turn(ControlId.FILTER, -500)
        assertEquals(0, fw.pattern.parts[2][Param.CUTOFF])
        assertEquals("Cutoff", fw.lcd().title)
        // FW 2.0 original value marker: saved value 127 = right end
        assertEquals(1f, fw.lcd().originalMark)
    }

    @Test fun shiftSelectsSecondaryKnobFunction() {
        fw.turn(ControlId.PITCH_GLIDE, 5)
        assertEquals(5, fw.pattern.parts[0][Param.PITCH])
        fw.press(ControlId.SHIFT); fw.turn(ControlId.PITCH_GLIDE, 30); fw.release(ControlId.SHIFT)
        assertEquals(30, fw.pattern.parts[0][Param.GLIDE])
        fw.press(ControlId.SHIFT); fw.turn(ControlId.OSC_EDIT, 1); fw.release(ControlId.SHIFT)
        assertEquals(1, fw.pattern.parts[0][Param.REVERSE])
    }

    @Test fun filterAndToggleButtons() {
        tap(ControlId.HPF); assertEquals(1, fw.pattern.parts[0][Param.FILTER_TYPE])
        assertEquals(LedColor.RED, fw.led(ControlId.HPF).color)
        assertEquals(LedColor.OFF, fw.led(ControlId.LPF).color)
        tap(ControlId.BPF); assertEquals(2, fw.pattern.parts[0][Param.FILTER_TYPE])
        tap(ControlId.AMP_EG); assertEquals(1, fw.pattern.parts[0][Param.AMP_EG])
        tap(ControlId.IFX_ON); tap(ControlId.IFX_ON); assertEquals(0, fw.pattern.parts[0][Param.IFX_ON])
        tap(ControlId.MFX_SEND); assertEquals(1, fw.pattern.parts[0][Param.MFX_SEND])
        shiftTap(ControlId.MFX_SEND); assertEquals(0, fw.pattern.parts[0][Param.BPM_SYNC])
    }

    @Test fun muteAndSolo() {
        tap(ControlId.PART_MUTE)
        pad(6)
        assertTrue(fw.isMuted(6)); assertTrue(eng.mutes[6])
        pad(6)
        assertFalse(fw.isMuted(6))
        assertTrue(eng.log.none { it.startsWith("on ") }, "mute mode must not trigger sounds")
        shiftTap(ControlId.PART_MUTE)
        pad(0)
        assertEquals((1 until 16).all { fw.isMuted(it) }, true)
        assertFalse(fw.isMuted(0))
    }

    @Test fun partEraseWithUndo() {
        tap(ControlId.SEQUENCER); pad(0); pad(8)
        fw.press(ControlId.PART_ERASE); pad(0); fw.release(ControlId.PART_ERASE)
        assertFalse(fw.pattern.parts[0].hasSteps())
        shiftTap(ControlId.EXIT)                         // undo
        assertTrue(fw.pattern.parts[0].steps[8].on)
        shiftTap(ControlId.EXIT)                         // undo again = redo
        assertFalse(fw.pattern.parts[0].hasSteps())
    }

    @Test fun keyboardUsesPatternScale() {
        fw.pattern.scale = 6 // aeolian
        tap(ControlId.KEYBOARD)
        fw.press(ControlId.PAD3)
        assertTrue(0 to 63 in eng.notesOn)  // C D Eb
        fw.release(ControlId.PAD3)
        assertEquals(72, fw.keyboardNote(8))  // pad 9 = one octave up
        tap(ControlId.RIGHT)
        assertEquals(72, fw.keyboardNote(0))
    }

    @Test fun chordModePlaysTriad() {
        fw.pattern.scale = 1
        tap(ControlId.CHORD)
        fw.press(ControlId.PAD1)
        assertEquals(setOf(0 to 60, 0 to 64, 0 to 67), eng.notesOn)
        fw.release(ControlId.PAD1)
        assertTrue(eng.notesOn.isEmpty())
    }

    @Test fun stepJump() {
        tap(ControlId.PLAY)
        tap(ControlId.STEP_JUMP); pad(8)
        assertEquals(8, eng.step)
        assertTrue("jump 8" in eng.log)
    }

    @Test fun realtimeRecordingQuantizes() {
        tap(ControlId.REC)
        assertTrue(fw.recArmed)
        tap(ControlId.PLAY)
        assertTrue(fw.recording)
        eng.step = 6; eng.fraction = 0.7f
        pad(2)                                            // trigger mode: records part 3
        assertTrue(fw.pattern.parts[2].steps[7].on)
        tap(ControlId.STOP)
        assertFalse(fw.recording)
    }

    @Test fun motionRecordingAndErase() {
        tap(ControlId.PLAY); tap(ControlId.REC)
        eng.step = 3
        fw.turn(ControlId.FILTER, -20)
        val lane = fw.pattern.motion.single()
        assertEquals(Param.CUTOFF, lane.param)
        assertEquals(107, lane.values[3])
        fw.press(ControlId.PART_ERASE); fw.turn(ControlId.FILTER, 1); fw.release(ControlId.PART_ERASE)
        assertTrue(fw.pattern.motion.isEmpty())
        assertTrue(eng.log.any { it == "clearMotion 0 cutoff" })
    }

    @Test fun motionLanesLimitedTo24() {
        tap(ControlId.PLAY); tap(ControlId.REC)
        for (p in 0 until 16) { fw.selectPart(p); fw.turn(ControlId.FILTER, -1); fw.turn(ControlId.RESONANCE, 1) }
        assertEquals(24, fw.pattern.motion.size)
    }

    @Test fun writeAndPatternSwitch() {
        tap(ControlId.SEQUENCER); pad(0)
        tap(ControlId.WRITE)
        assertEquals(Firmware.Screen.WRITE, fw.screen)
        fw.turn(ControlId.VALUE, 4)
        tap(ControlId.WRITE)
        assertEquals(4, fw.slot)
        assertTrue(fw.project.patterns[4].parts[0].steps[0].on)
        assertFalse(fw.project.patterns[0].parts[0].steps[0].on)
        assertEquals(setOf(4), fw.writtenSlots)
        assertFalse(fw.dirty)
    }

    @Test fun patternChangeWhilePlayingWaitsForPatternEnd() {
        tap(ControlId.SEQUENCER); pad(0)                 // unsaved edit
        tap(ControlId.PLAY)
        fw.turn(ControlId.VALUE, 1)
        fw.tick()
        assertEquals(0, fw.slot)
        assertEquals(1, fw.pendingSlot)
        assertTrue(fw.lcd().value.contains("P002"))
        eng.patternEnd(); fw.tick()
        assertEquals(1, fw.slot)
        // unsaved edit discarded, engine copy of slot 0 restored
        assertFalse(eng.loaded[0]!!.parts[0].steps[0].on)
    }

    @Test fun patternChangeWhileStoppedIsImmediate() {
        fw.turn(ControlId.VALUE, 10)
        assertEquals(10, fw.slot)
        assertEquals(10, eng.pattern)
        fw.turn(ControlId.VALUE, -100)
        assertEquals(0, fw.slot)
    }

    @Test fun tapTempo() {
        repeat(4) { tap(ControlId.TAP); now += 350 }
        assertEquals(171.4, fw.pattern.tempo, 0.1)
        assertEquals(fw.pattern.tempo, eng.curTempo)
    }

    @Test fun shiftValueChangesTempo() {
        fw.press(ControlId.SHIFT); fw.turn(ControlId.VALUE, 50); fw.release(ControlId.SHIFT)
        assertEquals(170.0, fw.pattern.tempo)
    }

    @Test fun patternMenuSetsChain() {
        tap(ControlId.MENU_ENTER)
        assertEquals(Firmware.Screen.PATTERN_MENU, fw.screen)
        while (fw.menuItems()[fw.menuIndex].label != "Chain To") tap(ControlId.RIGHT)
        fw.turn(ControlId.VALUE, 2)
        assertEquals(1, fw.pattern.chainTo)
        assertEquals("P002", fw.lcd().value)
        tap(ControlId.EXIT)
        assertEquals(Firmware.Screen.MAIN, fw.screen)
    }

    @Test fun globalMenuEnablesChain() {
        shiftTap(ControlId.MENU_ENTER)
        assertEquals(Firmware.Screen.GLOBAL_MENU, fw.screen)
        assertEquals("Pattern Chain", fw.lcd().title)
        fw.turn(ControlId.VALUE, 1)
        assertTrue(eng.chain)
    }

    @Test fun touchModes() {
        tap(ControlId.TOUCH_SCALE); assertEquals(1, eng.curTouchMode)
        fw.touch(0.5f, 0.5f, true); assertTrue(eng.log.last().startsWith("touchKey"))
        tap(ControlId.GATE_ARP); assertEquals(2, eng.curTouchMode)
        tap(ControlId.MASTER_FX); assertEquals(0, eng.curTouchMode)
        fw.touch(0.5f, 0.5f, true); assertEquals("mfx true", eng.log.last())
        tap(ControlId.MFX_HOLD); assertTrue(fw.mfxHold)
        assertEquals(2, fw.touchCount)
    }

    @Test fun patternSetAssignAndRecall() {
        fw.turn(ControlId.VALUE, 41)
        tap(ControlId.PATTERN_SET)
        shiftTap(ControlId.PAD5)
        assertEquals(41, fw.project.patternSet[4])
        fw.turn(ControlId.VALUE, -41)
        pad(4)
        assertEquals(41, fw.slot)
    }

    @Test fun powerOffBlanksAndIgnoresInput() {
        tap(ControlId.POWER)
        assertTrue(fw.lcd().blank)
        pad(0)
        assertTrue(eng.log.none { it.startsWith("on ") })
        tap(ControlId.POWER)
        assertFalse(fw.lcd().blank)
    }

    @Test fun projectJsonRoundTrip() {
        tap(ControlId.SEQUENCER); pad(3); fw.turn(ControlId.FILTER, -27)
        tap(ControlId.WRITE); fw.turn(ControlId.VALUE, 7); tap(ControlId.WRITE)
        val text = Json.write(fw.project.toJson())
        val p2 = Project.fromJson(Json.parse(text))
        assertEquals(Json.write(fw.project.toJson()), Json.write(p2.toJson()))
        assertTrue(p2.patterns[7].parts[0].steps[3].on)
        assertEquals(100, p2.patterns[7].parts[0][Param.CUTOFF])
    }
}
