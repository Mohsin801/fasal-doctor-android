package pk.fasaldoctor.app.presentation.onboarding

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.databinding.ItemOnboardingPageBinding
import pk.fasaldoctor.app.domain.model.AppLanguage

data class OnboardingPage(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val badgeIcon: Int,
    val showLanguagePicker: Boolean = false,
)

val ONBOARDING_PAGES = listOf(
    OnboardingPage(
        title = R.string.onboarding_welcome_title,
        body = R.string.onboarding_welcome_body,
        icon = R.drawable.ic_eco,
        badgeIcon = R.drawable.ic_translate,
        showLanguagePicker = true,
    ),
    OnboardingPage(
        title = R.string.onboarding_scan_title,
        body = R.string.onboarding_scan_body,
        icon = R.drawable.ic_photo_camera,
        badgeIcon = R.drawable.ic_cloud_off,
    ),
    OnboardingPage(
        title = R.string.onboarding_treat_title,
        body = R.string.onboarding_treat_body,
        icon = R.drawable.ic_volume_up,
        badgeIcon = R.drawable.ic_nav_history,
    ),
)

/** Static pages, so a plain RecyclerView.Adapter is enough (no DiffUtil needed). */
class OnboardingPagerAdapter(
    private val pages: List<OnboardingPage>,
    private val currentLanguage: AppLanguage,
    private val onLanguageSelected: (AppLanguage) -> Unit,
) : RecyclerView.Adapter<OnboardingPagerAdapter.PageViewHolder>() {

    override fun getItemCount() = pages.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder =
        PageViewHolder(
            ItemOnboardingPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) = holder.bind(pages[position])

    inner class PageViewHolder(
        private val binding: ItemOnboardingPageBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private val languageListener =
            MaterialButtonToggleGroup.OnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked) return@OnButtonCheckedListener
                val selected = when (checkedId) {
                    R.id.language_urdu -> AppLanguage.URDU
                    else -> AppLanguage.ENGLISH
                }
                if (selected != currentLanguage) onLanguageSelected(selected)
            }

        fun bind(page: OnboardingPage) = with(binding) {
            artIcon.setImageResource(page.icon)
            badgeIcon.setImageResource(page.badgeIcon)
            title.setText(page.title)
            body.setText(page.body)

            languageSection.isVisible = page.showLanguagePicker
            if (page.showLanguagePicker) {
                // Set the current choice without triggering a language change.
                languageGroup.removeOnButtonCheckedListener(languageListener)
                languageGroup.check(
                    if (currentLanguage == AppLanguage.URDU) R.id.language_urdu else R.id.language_english
                )
                languageGroup.addOnButtonCheckedListener(languageListener)
            }
        }
    }
}
