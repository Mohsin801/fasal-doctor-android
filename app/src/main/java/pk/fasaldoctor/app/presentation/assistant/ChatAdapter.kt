package pk.fasaldoctor.app.presentation.assistant

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.databinding.ItemChatBotBinding
import pk.fasaldoctor.app.databinding.ItemChatNoticeBinding
import pk.fasaldoctor.app.databinding.ItemChatTypingBinding
import pk.fasaldoctor.app.databinding.ItemChatUserBinding
import pk.fasaldoctor.app.domain.model.AssistantError
import pk.fasaldoctor.app.domain.model.DailyChatLimit

/** Chat rows: the farmer's questions, the assistant's answers, "typing" dots and error notices. */
class ChatAdapter(
    private val onSpeak: (ChatItem.Bot) -> Unit,
    private val onRetry: () -> Unit,
) : ListAdapter<ChatItem, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is ChatItem.User -> TYPE_USER
        is ChatItem.Bot -> TYPE_BOT
        ChatItem.Typing -> TYPE_TYPING
        is ChatItem.Notice -> TYPE_NOTICE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_USER -> UserHolder(ItemChatUserBinding.inflate(inflater, parent, false))
            TYPE_BOT -> BotHolder(ItemChatBotBinding.inflate(inflater, parent, false))
            TYPE_TYPING -> TypingHolder(ItemChatTypingBinding.inflate(inflater, parent, false))
            else -> NoticeHolder(ItemChatNoticeBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ChatItem.User -> (holder as UserHolder).bind(item)
            is ChatItem.Bot -> (holder as BotHolder).bind(item)
            ChatItem.Typing -> Unit
            is ChatItem.Notice -> (holder as NoticeHolder).bind(item)
        }
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        (holder as? TypingHolder)?.start()
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        (holder as? TypingHolder)?.stop()
    }

    private class UserHolder(private val binding: ItemChatUserBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ChatItem.User) {
            // The bubble background and its padding are on the TextView itself.
            binding.message.showChatText(item.text, overhangPadding = false)
            binding.scanTag.isVisible = item.aboutScan
        }
    }

    private inner class BotHolder(private val binding: ItemChatBotBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ChatItem.Bot) {
            binding.message.showChatText(item.text, overhangPadding = true)
            binding.speakButton.isVisible = item.canSpeak && !item.streaming
            binding.speakButton.setIconResource(if (item.speaking) R.drawable.ic_stop else R.drawable.ic_volume_up)
            binding.speakButton.contentDescription = binding.root.context.getString(
                if (item.speaking) R.string.cd_stop_reading else R.string.cd_read_aloud,
            )
            binding.speakButton.setOnClickListener { onSpeak(item) }
        }
    }

    private class TypingHolder(binding: ItemChatTypingBinding) : RecyclerView.ViewHolder(binding.root) {
        private val dots = listOf(binding.dot1, binding.dot2, binding.dot3)
        private var animator: Animator? = null

        fun start() {
            if (animator != null) return
            animator = AnimatorSet().apply {
                playTogether(
                    dots.mapIndexed { i, dot ->
                        ObjectAnimator.ofFloat(dot, View.ALPHA, 0.3f, 1f, 0.3f).apply {
                            duration = PULSE_MS
                            startDelay = i * PULSE_MS / 4
                            repeatCount = ValueAnimator.INFINITE
                        }
                    },
                )
                start()
            }
        }

        fun stop() {
            animator?.cancel()
            animator = null
            dots.forEach { it.alpha = 1f }
        }
    }

    private inner class NoticeHolder(private val binding: ItemChatNoticeBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ChatItem.Notice) {
            val context = binding.root.context
            val isError = item.error !in INFO_ERRORS
            val background = MaterialColors.getColor(
                binding.card, if (isError) com.google.android.material.R.attr.colorErrorContainer else com.google.android.material.R.attr.colorSecondaryContainer,
            )
            val foreground = MaterialColors.getColor(
                binding.card, if (isError) com.google.android.material.R.attr.colorOnErrorContainer else com.google.android.material.R.attr.colorOnSecondaryContainer,
            )
            binding.card.setCardBackgroundColor(background)
            binding.message.setTextColor(foreground)
            binding.icon.imageTintList = ColorStateList.valueOf(foreground)
            binding.icon.setImageResource(item.error.iconRes)
            binding.message.text = if (item.error == AssistantError.DAILY_LIMIT) {
                context.getString(R.string.assistant_daily_limit, DailyChatLimit.PER_DAY)
            } else {
                context.getString(item.error.messageRes)
            }
            binding.retryButton.isVisible = item.canRetry
            binding.retryButton.setTextColor(foreground)
            binding.retryButton.iconTint = ColorStateList.valueOf(foreground)
            binding.retryButton.setOnClickListener { onRetry() }
        }
    }

    private object Diff : DiffUtil.ItemCallback<ChatItem>() {
        override fun areItemsTheSame(oldItem: ChatItem, newItem: ChatItem) = oldItem.key == newItem.key
        override fun areContentsTheSame(oldItem: ChatItem, newItem: ChatItem) = oldItem == newItem
    }

    private companion object {
        const val TYPE_USER = 0
        const val TYPE_BOT = 1
        const val TYPE_TYPING = 2
        const val TYPE_NOTICE = 3
        const val PULSE_MS = 900L

        /** Not failures of the app: shown in the calmer secondary colours. */
        val INFO_ERRORS = setOf(AssistantError.OFFLINE, AssistantError.DAILY_LIMIT, AssistantError.QUOTA, AssistantError.BUSY)
    }
}

@get:StringRes
val AssistantError.messageRes: Int
    get() = when (this) {
        AssistantError.OFFLINE -> R.string.assistant_error_offline
        AssistantError.NETWORK -> R.string.assistant_error_network
        AssistantError.QUOTA -> R.string.assistant_error_quota
        AssistantError.BUSY -> R.string.assistant_error_busy
        AssistantError.DAILY_LIMIT -> R.string.assistant_daily_limit
        AssistantError.BLOCKED -> R.string.assistant_error_blocked
        AssistantError.UNAVAILABLE -> R.string.assistant_error_unavailable
        AssistantError.UNKNOWN -> R.string.assistant_error_unknown
    }

@get:DrawableRes
private val AssistantError.iconRes: Int
    get() = when (this) {
        AssistantError.OFFLINE, AssistantError.NETWORK -> R.drawable.ic_cloud_off
        AssistantError.DAILY_LIMIT, AssistantError.QUOTA, AssistantError.BUSY -> R.drawable.ic_info
        else -> R.drawable.ic_warning
    }
