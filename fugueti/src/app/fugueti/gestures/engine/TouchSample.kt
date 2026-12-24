/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.gestures.engine

/** Platform independent touch action, mirrors the masked MotionEvent actions we care about. */
enum class TouchAction { DOWN, POINTER_DOWN, MOVE, POINTER_UP, UP, CANCEL }

/**
 * One finger on the screen, in pixels.
 *
 * Mutable so the motion adapter can reuse one instance per finger across events. Equality is
 * still by value. Do not keep a pointer past the next [MotionEventAdapter.toSample] call.
 */
class TouchPointer(var id: Int, var x: Float, var y: Float) {
    fun set(id: Int, x: Float, y: Float) {
        this.id = id
        this.x = x
        this.y = y
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TouchPointer) return false
        return id == other.id && x == other.x && y == other.y
    }

    override fun hashCode(): Int {
        var result = id
        result = 31 * result + x.hashCode()
        result = 31 * result + y.hashCode()
        return result
    }

    override fun toString(): String = "TouchPointer(id=$id, x=$x, y=$y)"
}

/**
 * A snapshot of the screen at one instant: what happened ([action]), when ([timeMs]) and where
 * every finger currently on the screen is ([pointers]). For POINTER_UP and UP the lifted finger
 * is still listed, exactly like Android does; for POINTER_UP [liftedId] says which one it is.
 *
 * Not a data class: the motion adapter reuses one sample and fills it in place. Callers that
 * build their own samples (the unit tests) still get a fresh instance from the constructor.
 */
class TouchSample(
    var action: TouchAction,
    var timeMs: Long,
    var pointers: List<TouchPointer>,
    var liftedId: Int = NO_ID,
) {
    val pointerCount: Int get() = pointers.size

    fun pointer(id: Int): TouchPointer? {
        for (i in pointers.indices) {
            val p = pointers[i]
            if (p.id == id) return p
        }
        return null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TouchSample) return false
        return action == other.action && timeMs == other.timeMs && pointers == other.pointers
    }

    override fun hashCode(): Int {
        var result = action.hashCode()
        result = 31 * result + timeMs.hashCode()
        result = 31 * result + pointers.hashCode()
        return result
    }

    override fun toString(): String = "TouchSample(action=$action, timeMs=$timeMs, pointers=$pointers)"

    companion object {
        /** [liftedId] when no finger lifted, or it is not known which one did. */
        const val NO_ID = -1

        /** Convenience for one finger samples, mostly used by tests. */
        fun single(action: TouchAction, timeMs: Long, x: Float, y: Float) =
            TouchSample(action, timeMs, listOf(TouchPointer(0, x, y)))
    }
}
