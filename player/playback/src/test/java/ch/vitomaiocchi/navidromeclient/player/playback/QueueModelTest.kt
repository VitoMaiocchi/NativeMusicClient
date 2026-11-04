/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Checks the queue arithmetic against a plain list model over long random command sequences.
*/

package ch.vitomaiocchi.navidromeclient.player.playback

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.LazyList
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueModelTest {

    private class Model {
        val rows = ArrayList<String>()
        var activeSize = 0
        var current: String? = null
        val history = ArrayList<String>()

        fun start(ids: List<String>, index: Int) {
            val kept = rows.take(activeSize)
            val from = index.coerceIn(0, ids.size - 1)
            rows.clear()
            rows.addAll(kept)
            rows.addAll(ids.subList(from + 1, ids.size))
            activeSize = kept.size
            current = null
            history.clear()
        }

        fun stage(ids: List<String>, index: Int) {
            val kept = rows.take(activeSize)
            val from = index.coerceIn(0, ids.size - 1)
            rows.clear()
            rows.addAll(kept)
            rows.addAll(ids.subList(from, ids.size))
            activeSize = kept.size
            current = null
            history.clear()
        }

        fun advance(): String? {
            if (rows.isEmpty()) return null
            current?.let(::remember)
            val first = rows.removeAt(0)
            if (activeSize > 0) activeSize--
            current = null
            return first
        }

        fun add(id: String) {
            rows.add(activeSize, id)
            activeSize++
        }

        fun back(): ModelBack {
            val cur = current ?: return ModelBack.None
            if (history.isEmpty()) return ModelBack.Restart
            val previous = history.removeAt(history.size - 1)
            rows.add(0, cur)
            activeSize++
            current = previous
            return ModelBack.Previous(previous)
        }

        fun move(from: Int, to: Int) {
            if (from !in rows.indices || to !in rows.indices) return
            val moved = rows.removeAt(from)
            rows.add(to, moved)
            activeSize = when {
                from < activeSize && to >= activeSize -> activeSize - 1
                from >= activeSize && to < activeSize -> activeSize + 1
                else -> activeSize
            }
        }

        fun remove(index: Int) {
            if (index !in rows.indices) return
            rows.removeAt(index)
            if (index < activeSize) activeSize--
        }

        fun clear() {
            rows.clear()
            activeSize = 0
            current = null
            history.clear()
        }

        private fun remember(id: String) {
            history += id
            while (history.size > HISTORY_LIMIT) history.removeAt(0)
        }
    }

    private sealed interface ModelBack {
        data class Previous(val id: String) : ModelBack

        data object Restart : ModelBack

        data object None : ModelBack
    }

    private class Fixture(size: Int) {
        val core = QueueCore()
        val model = Model()
        val list = FakeLazyList((0 until size).map { resolved(testTrack(it)) })
        val ids = (0 until size).map { "track$it" }

        fun assertSame(step: String) {
            val snapshot = core.snapshot()
            assertEquals("$step: current", model.current, snapshot.current?.id)
            assertEquals("$step: active", model.rows.take(model.activeSize), snapshot.activeQueue.ids())
            assertEquals(
                "$step: passive",
                model.rows.drop(model.activeSize),
                snapshot.passiveQueue.ids(),
            )
            assertEquals("$step: history", model.history, core.export().history.map { it.id })
            assertEquals("$step: active size", model.activeSize, core.export().activeSize)
        }
    }

    @Test
    fun `random commands always agree with the plain list model`() = runBlocking {
        val library = FakeLibrary((0 until TRACKS).map { testTrack(it) })
        val random = Random(SEED)
        val fixture = Fixture(TRACKS)

        repeat(STEPS) { step ->
            val op = random.nextInt(9)
            val label = "step $step op $op"
            when (op) {
                0 -> {
                    val index = random.nextInt(TRACKS)
                    fixture.core.start(fixture.list, index)
                    fixture.model.start(fixture.ids, index)
                    fixture.core.setCurrent(testTrack(index))
                    fixture.model.current = fixture.ids[index]
                }

                1 -> {
                    val index = random.nextInt(TRACKS)
                    fixture.core.stage(fixture.list, index)
                    fixture.model.stage(fixture.ids, index)
                }

                2 -> {
                    val track = testTrack(random.nextInt(TRACKS))
                    fixture.core.add(track)
                    fixture.model.add(track.id)
                }

                3 -> {
                    val expected = fixture.model.advance()
                    val actual = fixture.core.advance()?.peek()?.id
                    assertEquals("$label: advance", expected, actual)
                }

                4 -> {
                    val expected = fixture.model.back()
                    val actual = fixture.core.back()
                    when (expected) {
                        ModelBack.None -> assertEquals("$label: back none", QueueCoreBack.None, actual.kind())
                        ModelBack.Restart -> assertEquals("$label: back restart", QueueCoreBack.Restart, actual.kind())
                        is ModelBack.Previous ->
                            assertEquals("$label: back previous", expected.id, actual.trackId())
                    }
                }

                5 -> {
                    val from = random.nextInt(-2, TRACKS + 2)
                    val to = random.nextInt(-2, TRACKS + 2)
                    fixture.core.move(from, to)
                    fixture.model.move(from, to)
                }

                6 -> {
                    val index = random.nextInt(-2, TRACKS + 2)
                    fixture.core.remove(index)
                    fixture.model.remove(index)
                }

                7 -> {
                    val track = testTrack(random.nextInt(TRACKS))
                    fixture.core.setCurrent(track)
                    fixture.model.current = track.id
                }

                else -> if (random.nextInt(16) == 0) {
                    fixture.core.clear()
                    fixture.model.clear()
                }
            }
            fixture.assertSame(label)
        }
    }

    @Test
    fun `restoring an exported queue reproduces it`() = runBlocking {
        val library = FakeLibrary((0 until TRACKS).map { testTrack(it) })
        val random = Random(SEED + 1)
        val fixture = Fixture(TRACKS)

        repeat(200) { step ->
            when (step % 5) {
                0 -> {
                    fixture.core.start(fixture.list, random.nextInt(TRACKS))
                    fixture.core.setCurrent(testTrack(random.nextInt(TRACKS)))
                }

                1 -> fixture.core.add(testTrack(random.nextInt(TRACKS)))
                2 -> fixture.core.advance()
                3 -> fixture.core.back()
                else -> fixture.core.move(random.nextInt(TRACKS), random.nextInt(TRACKS))
            }
        }

        val exported = fixture.core.export()
        val restored = QueueCore()
        restored.setTrackList(fixture.core.trackList())
        assertEquals(true, restored.restore(exported, fixture.list))

        val before = fixture.core.snapshot()
        val after = restored.snapshot()
        assertEquals(before.current?.id, after.current?.id)
        assertEquals(before.activeQueue.ids(), after.activeQueue.ids())
        assertEquals(before.passiveQueue.ids(), after.passiveQueue.ids())
        assertEquals(
            exported.history.map { it.id },
            restored.export().history.map { it.id },
        )
        assertEquals(exported.activeSize, restored.export().activeSize)
    }

    private companion object {
        const val TRACKS = 6

        const val STEPS = 4000

        const val SEED = 20261104

        const val HISTORY_LIMIT = 200
    }
}

private enum class QueueCoreBack { Move, Restart, None }

private fun Back.kind(): QueueCoreBack = when (this) {
    is Back.Move -> QueueCoreBack.Move
    Back.Restart -> QueueCoreBack.Restart
    Back.None -> QueueCoreBack.None
}

private fun Back.trackId(): String? = (this as? Back.Move)?.track?.id

private fun resolved(track: Track): Entry<Track> = object : Entry<Track> {
    override fun peek(): Track = track

    override fun observe(): kotlinx.coroutines.flow.Flow<Track?> = kotlinx.coroutines.flow.flowOf(track)
}

private fun LazyList<Track>.ids(): List<String> = (0 until size).map { this[it].peek()!!.id }
