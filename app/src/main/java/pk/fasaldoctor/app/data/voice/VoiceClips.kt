package pk.fasaldoctor.app.data.voice

import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.model.WheatRustRule

/**
 * Optional pre-recorded Urdu fallback clips: `assets/voice/ur/<key>.mp3`. The app currently ships
 * none: a missing file simply means no fallback, and the result
 * screen offers to install Google's free offline Urdu voice instead.
 *
 * Keys: the content key of the advice shown, or `wheat_rust_brown` / `wheat_rust_yellow` for the
 * general "Wheat rust (likely X)" title, whose spoken title depends on the likely rust.
 */
object VoiceClips {

    fun urduClipFor(advice: ScanAdvice, labelKey: String): String {
        val key = if (advice.contentKey == WheatRustRule.GENERAL_RUST) {
            "wheat_rust_" + labelKey.removePrefix("wheat_").removeSuffix("_rust")
        } else {
            advice.contentKey
        }
        return "voice/ur/$key.mp3"
    }
}
