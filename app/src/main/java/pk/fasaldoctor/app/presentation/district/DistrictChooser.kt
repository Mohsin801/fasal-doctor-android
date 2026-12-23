package pk.fasaldoctor.app.presentation.district

import android.Manifest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import pk.fasaldoctor.app.domain.usecase.DetectDistrictUseCase

/**
 * "Your district" flow, shared by the map, Settings and the result screen:
 *
 * 1. A dialog explains, in the app language, why the location is asked for: only to find the
 *    district on the phone; the exact location never leaves it.
 * 2. "Use my location" asks for coarse location and looks the district up on the phone.
 * 3. "Choose from list", a denied permission, or no fix opens [DistrictPickerBottomSheet].
 *
 * Create it as a property of the fragment (it registers a permission launcher). [onChosen] gets
 * the chosen district; the caller saves it.
 */
class DistrictChooser(
    private val fragment: Fragment,
    private val onChosen: (District) -> Unit,
) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun detectDistrict(): DetectDistrictUseCase
        fun districtRepository(): DistrictRepository
    }

    private val dependencies by lazy {
        EntryPointAccessors.fromApplication(fragment.requireContext().applicationContext, Dependencies::class.java)
    }

    private val permissionLauncher =
        fragment.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                locate()
            } else {
                snackbar(R.string.district_permission_denied)
                openList()
            }
        }

    init {
        fragment.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                fragment.childFragmentManager.setFragmentResultListener(
                    DistrictPickerBottomSheet.REQUEST_KEY,
                    fragment,
                ) { _, result ->
                    val code = result.getString(DistrictPickerBottomSheet.KEY_CODE) ?: return@setFragmentResultListener
                    fragment.lifecycleScope.launch {
                        dependencies.districtRepository().find(code)?.let(::choose)
                    }
                }
            }
        })
    }

    fun show() {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.district_dialog_title)
            .setMessage(R.string.district_dialog_body)
            .setPositiveButton(R.string.district_use_location) { _, _ -> requestLocation() }
            .setNeutralButton(R.string.district_choose_list) { _, _ -> openList() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun openList() {
        val manager = fragment.childFragmentManager
        if (manager.findFragmentByTag(DistrictPickerBottomSheet.TAG) == null) {
            DistrictPickerBottomSheet().show(manager, DistrictPickerBottomSheet.TAG)
        }
    }

    private fun requestLocation() {
        // Coarse only: the district needs no precise position.
        permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun locate() {
        val view = fragment.view ?: return
        val progress = Snackbar.make(view, R.string.district_locating, Snackbar.LENGTH_INDEFINITE).apply { show() }
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val district = dependencies.detectDistrict()()
            progress.dismiss()
            if (district != null) {
                choose(district)
            } else {
                snackbar(R.string.district_not_found)
                openList()
            }
        }
    }

    private fun choose(district: District) {
        onChosen(district)
        val view = fragment.view ?: return
        Snackbar.make(
            view,
            fragment.getString(R.string.district_set, fragment.requireContext().districtName(district)),
            Snackbar.LENGTH_LONG,
        ).show()
    }

    private fun snackbar(message: Int) {
        fragment.view?.let { Snackbar.make(it, message, Snackbar.LENGTH_LONG).show() }
    }
}
