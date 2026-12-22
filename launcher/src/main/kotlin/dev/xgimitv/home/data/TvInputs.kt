package dev.xgimitv.home.data

import android.content.Context
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.tip.InputWake

/** A hardware input as `config.json` and the Tip name it (`hdmi1..3`, `av`). */
class Port(val name: String, val inputId: String)

/**
 * The hardware inputs the TV input framework lists. The callback lives as long as the process, so an input that wakes
 * while another app is in front is still known at the next settle.
 */
class TvInputs(context: Context) {
    private val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager?

    var lastWake: InputWake? = null
        private set

    /** Called on the main thread when an input's state changes. */
    var onChange: (() -> Unit)? = null

    private val states = HashMap<String, Int>()

    init {
        manager?.registerCallback(
            object : TvInputManager.TvInputCallback() {
                override fun onInputStateChanged(inputId: String, state: Int) {
                    val before = states.put(inputId, state)
                    if (state == TvInputManager.INPUT_STATE_CONNECTED && before != null && before != state) {
                        val name = ports().firstOrNull { it.inputId == inputId }?.name
                        if (name != null) lastWake = InputWake(name, System.currentTimeMillis())
                    }
                    onChange?.invoke()
                }
            },
            Handler(Looper.getMainLooper()),
        )
        for (port in ports()) state(port)?.let { states[port.inputId] = it }
    }

    /** HDMI inputs in id order as `hdmi1..3`, then the first composite input as `av`. */
    fun ports(): List<Port> {
        val inputs = manager?.tvInputList.orEmpty().sortedBy { it.id }
        val hdmi = inputs.filter { it.type == TvInputInfo.TYPE_HDMI && it.parentId == null }
            .take(3)
            .mapIndexed { index, info -> Port("hdmi${index + 1}", info.id) }
        val av = inputs.firstOrNull { it.type == TvInputInfo.TYPE_COMPOSITE }?.let { Port("av", it.id) }
        return hdmi + listOfNotNull(av)
    }

    /** One of the `TvInputManager.INPUT_STATE_*` values, or null when the framework cannot say. */
    fun state(port: Port): Int? = try {
        manager?.getInputState(port.inputId)
    } catch (e: IllegalArgumentException) {
        null // the input disappeared since the list was read
    }
}
