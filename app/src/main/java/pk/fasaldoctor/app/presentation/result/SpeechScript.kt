package pk.fasaldoctor.app.presentation.result

import android.content.Context
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.ScanAdvice

/**
 * What the Listen button says, as separate parts (spoken with short pauses): the title, the
 * summary, the treatment (or care) heading and items, and for diseases a short safety note.
 * Any recorded Urdu clips added later ([pk.fasaldoctor.app.data.voice.VoiceClips]) should say the same.
 */
object SpeechScript {

    fun build(context: Context, title: String, advice: ScanAdvice): List<String> {
        val info = advice.info ?: return listOf(title)
        val healthy = advice.isHealthy
        val useTreatment = !healthy && info.treatment.isNotEmpty()
        val items = if (useTreatment) info.treatment else info.prevention
        val heading = when {
            useTreatment -> R.string.result_section_treatment
            healthy -> R.string.result_section_care
            else -> R.string.result_section_prevention
        }
        return buildList {
            add(title)
            add(info.summary)
            if (items.isNotEmpty()) {
                add(context.getString(heading))
                addAll(items)
            }
            if (!healthy) add(context.getString(R.string.voice_disclaimer))
        }.filter { it.isNotBlank() }
    }
}
