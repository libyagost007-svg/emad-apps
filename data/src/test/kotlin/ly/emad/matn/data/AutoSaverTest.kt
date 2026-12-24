package ly.emad.matn.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import ly.emad.matn.model.SaveError
import ly.emad.matn.model.SaveState
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSaverTest {
    private class Doc { var text = ""; var saved = ""; val times = ArrayList<Long>(); var fail: Throwable? = null; var slow = 0L }
    private fun TestScope.saver(d: Doc) = AutoSaver(this, { testScheduler.currentTime }, { d.text }, { t -> delay(d.slow); d.fail?.let { throw it }; d.times += testScheduler.currentTime; d.saved = t }, {}, { if (it.message == "full") SaveError.NO_SPACE else SaveError.OTHER })

    @Test fun savesAfterAPause() = runTest { val d = Doc(); val s = saver(d); assertEquals(SaveState.Saved, s.state.value)
        d.text = "a"; s.changed(); assertEquals(SaveState.Saving, s.state.value); advanceTimeBy(399); runCurrent(); assertEquals("", d.saved); advanceTimeBy(2); assertEquals("a", d.saved); assertEquals(SaveState.Saved, s.state.value) }
    @Test fun keepsSavingWhileTypingGoesOn() = runTest { val d = Doc(); val s = saver(d)
        repeat(100) { d.text += "x"; s.changed(); advanceTimeBy(100) }; assertTrue("lost more than a second", d.text.length - d.saved.length <= 10); advanceUntilIdle(); assertEquals(d.text, d.saved)
        for (i in 1 until d.times.size) assertTrue(d.times[i] - d.times[i - 1] <= 1100); assertTrue("wrote for every letter", d.times.size <= 12) }
    @Test fun aLetterDuringTheWriteIsSavedNext() = runTest { val d = Doc().apply { slow = 300 }; val s = saver(d)
        d.text = "a"; s.changed(); advanceTimeBy(500); d.text = "ab"; s.changed(); advanceTimeBy(250); assertEquals("a", d.saved); assertEquals(SaveState.Saving, s.state.value); advanceUntilIdle(); assertEquals("ab", d.saved); assertEquals(SaveState.Saved, s.state.value) }
    @Test fun aFailureKeepsTheTextAndRetriesAlone() = runTest { val d = Doc(); val s = saver(d); d.fail = Exception("full"); d.text = "a"; s.changed(); advanceTimeBy(450)
        assertEquals(SaveState.Failed(SaveError.NO_SPACE), s.state.value); d.text = "ab"; s.changed(); assertTrue(s.state.value is SaveState.Failed); d.fail = null; advanceTimeBy(2100); assertEquals("ab", d.saved); assertEquals(SaveState.Saved, s.state.value) }
    @Test fun retryDoesNotWait() = runTest { val d = Doc(); val s = saver(d); d.fail = Exception("x"); d.text = "a"; s.changed(); advanceTimeBy(20000); d.fail = null; s.retry(); runCurrent(); assertEquals("a", d.saved) }
    @Test fun leavingSavesAtOnceAndStopsRetrying() = runTest { val d = Doc(); val s = saver(d); d.text = "a"; s.changed(); assertTrue(s.sleep()); assertEquals("a", d.saved)
        d.fail = Exception("x"); d.text = "b"; s.changed(); assertFalse(s.sleep()); val t = testScheduler.currentTime; advanceUntilIdle(); assertEquals("a timer ran in the background", t, testScheduler.currentTime); assertTrue(s.pending)
        d.fail = null; s.wake(); advanceUntilIdle(); assertEquals("b", d.saved) }
    @Test fun nothingChangedNothingWritten() = runTest { val d = Doc(); val s = saver(d); assertTrue(s.flush()); assertTrue(s.sleep()); s.wake(); advanceUntilIdle(); assertEquals(0, d.times.size); assertEquals(0L, testScheduler.currentTime) }
    @Test fun twoFlushesDoNotOverlap() = runTest { val d = Doc().apply { slow = 100 }; val s = saver(d); d.text = "a"; s.changed(); launch { s.flush() }; launch { s.flush() }; advanceUntilIdle(); assertEquals(1, d.times.size) }
}
