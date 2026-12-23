package pk.fasaldoctor.app.presentation.scan

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.fragment.app.setFragmentResult
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.labelRes
import pk.fasaldoctor.app.databinding.BottomSheetLowConfidenceBinding
import pk.fasaldoctor.app.databinding.ViewTipRowBinding
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.RejectReason

/**
 * "Retake photo" sheet with photo tips, shown when the model gives no reliable answer.
 * The chosen action goes back to [ScanFragment] as a fragment result ([REQUEST_KEY]).
 */
class LowConfidenceBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetLowConfidenceBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = BottomSheetLowConfidenceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        val reason = RejectReason.valueOf(args.getString(ARG_REASON) ?: RejectReason.LOW_CONFIDENCE.name)
        val crop = Crop.valueOf(args.getString(ARG_CROP) ?: Crop.DEFAULT.name)

        if (reason == RejectReason.NOT_RECOGNISED) {
            binding.sheetIcon.setImageResource(R.drawable.ic_eco)
            binding.sheetTitle.text = getString(R.string.retake_title_not_recognised, getString(crop.labelRes))
            binding.sheetBody.setText(R.string.retake_body_not_recognised)
        } else {
            binding.sheetIcon.setImageResource(R.drawable.ic_center_focus)
            binding.sheetTitle.setText(R.string.retake_title_unsure)
            binding.sheetBody.setText(R.string.retake_body_unsure)
        }

        binding.tipLight.bind(R.drawable.ic_wb_sunny, R.string.retake_tip_light)
        binding.tipFill.bind(R.drawable.ic_crop_free, R.string.retake_tip_fill)
        binding.tipFocus.bind(R.drawable.ic_center_focus, R.string.retake_tip_focus)
        binding.tipCrop.bind(R.drawable.ic_eco, R.string.retake_tip_crop)

        binding.retakeButton.setOnClickListener { finishWith(ACTION_RETAKE) }
        binding.galleryButton.setOnClickListener { finishWith(ACTION_GALLERY) }
    }

    private fun ViewTipRowBinding.bind(@DrawableRes icon: Int, @StringRes text: Int) {
        tipIcon.setImageResource(icon)
        tipText.setText(text)
    }

    private fun finishWith(action: String) {
        setFragmentResult(REQUEST_KEY, Bundle().apply { putString(KEY_ACTION, action) })
        dismiss()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "LowConfidenceBottomSheet"
        const val REQUEST_KEY = "retake_request"
        const val KEY_ACTION = "action"
        const val ACTION_RETAKE = "retake"
        const val ACTION_GALLERY = "gallery"

        private const val ARG_REASON = "reason"
        private const val ARG_CROP = "crop"

        fun newInstance(reason: RejectReason, crop: Crop) = LowConfidenceBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_REASON, reason.name)
                putString(ARG_CROP, crop.name)
            }
        }
    }
}
