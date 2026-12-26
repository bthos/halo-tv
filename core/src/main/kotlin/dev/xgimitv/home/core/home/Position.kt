package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.shelf.SearchState
import dev.xgimitv.home.core.shelf.ShelfKind
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.system.AccessId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The record written at a Leave: the stack, where each level stands and what its pages were showing. */
@Serializable
data class Position(
    val format: Int = FORMAT,
    val boot: Int,
    /** When the APK that wrote this was installed. */
    val build: Long,
    val nav: NavStack,
    val top: Spot,
    val shelf: ShelfKind? = null,
    /** [ShelfTitle.key] of the open card; the title itself is found in local data again. */
    val card: String? = null,
    val search: SearchState? = null,
    val closed: String? = null,
    val closedKey: String? = null,
    val accessOpened: AccessId? = null,
) {
    /** A card whose [title] cannot be built gives the level below it (AC-15). */
    fun withCard(title: ShelfTitle?): Position {
        if (title != null || nav.top != Screen.MOVIE) return this
        val pop = nav.pop()!!
        return copy(nav = pop.stack, top = pop.below, card = null)
    }

    companion object {
        const val FORMAT = 1

        /** A phone setup screen is never restored: what opened it is recorded instead (AC-20). */
        fun capture(
            boot: Int,
            build: Long,
            nav: NavStack,
            top: Spot,
            shelf: ShelfKind? = null,
            card: String? = null,
            search: SearchState? = null,
            closed: String? = null,
            closedKey: String? = null,
            accessOpened: AccessId? = null,
        ): Position {
            val setup = if (nav.top == Screen.SETUP || nav.top == Screen.SETUP_HA) nav.pop() else null
            return Position(
                FORMAT, boot, build, setup?.stack ?: nav, setup?.below ?: top,
                shelf, card, search, closed, closedKey, accessOpened,
            )
        }
    }
}

object PositionCodec {
    // Defaults are written out: without the format an old record would read back as the current one.
    private val json = Json { encodeDefaults = true }

    fun encode(position: Position): String = json.encodeToString(Position.serializer(), position)

    /** Null for anything that cannot be applied: Home then starts as usual (AC-7, AC-8). */
    fun decode(text: String?, boot: Int, build: Long): Position? {
        if (text == null) return null
        val read = try {
            json.decodeFromString(Position.serializer(), text)
        } catch (e: SerializationException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (read.format != Position.FORMAT || read.build != build || read.boot < 0 || read.boot != boot) return null
        val usable = read.nav.frames.all {
            when (it.screen) {
                Screen.SETUP, Screen.SETUP_HA -> false
                Screen.SHELF -> read.shelf != null
                Screen.MOVIE -> read.card != null
                else -> true
            }
        }
        return read.takeIf { usable }
    }
}
