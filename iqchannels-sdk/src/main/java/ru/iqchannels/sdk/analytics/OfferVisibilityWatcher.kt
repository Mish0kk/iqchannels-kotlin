package ru.iqchannels.sdk.analytics

import android.view.View
import android.view.ViewTreeObserver
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ru.iqchannels.sdk.schema.ChatMessage

class OfferVisibilityWatcher(
    private val recyclerView: RecyclerView,
    private val messageAt: (Int) -> ChatMessage?,
) {
    val gate = VisibilityGate()

    var onOfferShown: ((message: ChatMessage) -> Unit)? = null
    var onOfferHidden: ((message: ChatMessage) -> Unit)? = null

    private val scrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrolled(
                rv: RecyclerView,
                dx: Int,
                dy: Int,
            ) {
                recompute()
            }
        }

    private val attachListener =
        object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                view.post { recompute() }
            }

            override fun onChildViewDetachedFromWindow(view: View) {
                recompute()
            }
        }

    private var layoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private val knownMessages = mutableMapOf<Long, ChatMessage>()

    fun start() {
        recyclerView.addOnScrollListener(scrollListener)
        recyclerView.addOnChildAttachStateChangeListener(attachListener)
        layoutListener =
            ViewTreeObserver.OnGlobalLayoutListener { recompute() }.also {
                recyclerView.viewTreeObserver.addOnGlobalLayoutListener(it)
            }
    }

    fun stop() {
        recyclerView.removeOnScrollListener(scrollListener)
        recyclerView.removeOnChildAttachStateChangeListener(attachListener)
        layoutListener?.let {
            recyclerView.viewTreeObserver.removeOnGlobalLayoutListener(it)
        }
        layoutListener = null
    }

    fun resetGate() {
        gate.reset()
        recompute()
    }

    fun recompute() {
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val visibleMessages = mutableMapOf<Long, ChatMessage>()

        for (index in 0 until layoutManager.childCount) {
            visibleOfferAt(layoutManager, index)?.let { message ->
                visibleMessages[message.Id] = message
                knownMessages[message.Id] = message
            }
        }

        val diff = gate.update(currentlyVisible = visibleMessages.keys)
        for (id in diff.shown) {
            visibleMessages[id]?.let { onOfferShown?.invoke(it) }
        }
        for (id in diff.hidden) {
            knownMessages.remove(id)?.let { onOfferHidden?.invoke(it) }
        }
    }

    private fun visibleOfferAt(
        layoutManager: LinearLayoutManager,
        index: Int,
    ): ChatMessage? =
        layoutManager.getChildAt(index)?.let { child ->
            messageAt(layoutManager.getPosition(child))
                ?.takeIf { it.isMailingOffer && isMostlyVisible(child) }
        }

    private fun isMostlyVisible(child: View): Boolean {
        if (child.height <= 0) {
            return false
        }
        val visibleTop = maxOf(child.top, recyclerView.paddingTop)
        val visibleBottom = minOf(child.bottom, recyclerView.height - recyclerView.paddingBottom)
        val visibleHeight = visibleBottom - visibleTop
        return visibleHeight > 0 && visibleHeight.toFloat() / child.height >= VISIBLE_RATIO
    }

    companion object {
        private const val VISIBLE_RATIO = 0.5f
    }
}
