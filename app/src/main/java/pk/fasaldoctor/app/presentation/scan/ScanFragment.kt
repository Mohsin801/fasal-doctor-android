package pk.fasaldoctor.app.presentation.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.TapToFocusInfo
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.databinding.FragmentScanBinding
import pk.fasaldoctor.app.domain.model.Crop
import java.io.File

/**
 * Scan tab: crop chips, CameraX preview (tap to focus, pinch to zoom, flash) with a leaf guide,
 * and the Photo Picker (no storage permission). The photo is analysed on the device by
 * [ScanViewModel]; an accepted scan opens the result screen, otherwise the retake sheet shows.
 */
@AndroidEntryPoint
class ScanFragment : Fragment() {

    private var _binding: FragmentScanBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ScanViewModel by viewModels()

    private var cameraController: LifecycleCameraController? = null
    private var flashMode = ImageCapture.FLASH_MODE_OFF

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { updateCameraState() }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.analyze(uri.toString())
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentScanBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        flashMode = savedInstanceState?.getInt(STATE_FLASH_MODE) ?: ImageCapture.FLASH_MODE_OFF
        renderFlashButton()

        binding.cropGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val crop = if (checkedIds.firstOrNull() == R.id.chip_cotton) Crop.COTTON else Crop.WHEAT
            viewModel.selectCrop(crop)
        }
        binding.galleryButton.setOnClickListener { launchGallery() }
        binding.shutterButton.setOnClickListener { takePhoto() }
        binding.flashButton.setOnClickListener { cycleFlashMode() }

        childFragmentManager.setFragmentResultListener(
            LowConfidenceBottomSheet.REQUEST_KEY,
            viewLifecycleOwner,
        ) { _, result ->
            if (result.getString(LowConfidenceBottomSheet.KEY_ACTION) == LowConfidenceBottomSheet.ACTION_GALLERY) {
                launchGallery()
            }
            // ACTION_RETAKE: the live camera is already showing behind the sheet.
        }

        observeViewModel()

        if (!hasCameraPermission() && !viewModel.permissionRequested) {
            viewModel.permissionRequested = true
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        // Also catches a permission granted from system settings while the app was in the background.
        updateCameraState()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_FLASH_MODE, flashMode)
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.crop.collect { crop ->
                        val chipId = if (crop == Crop.COTTON) R.id.chip_cotton else R.id.chip_wheat
                        if (binding.cropGroup.checkedChipId != chipId) binding.cropGroup.check(chipId)
                    }
                }
                launch {
                    viewModel.isAnalyzing.collect { analyzing ->
                        binding.analyzingOverlay.isVisible = analyzing
                        binding.shutterButton.isEnabled = !analyzing
                        binding.galleryButton.isEnabled = !analyzing
                    }
                }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    private fun handleEvent(event: ScanEvent) {
        when (event) {
            is ScanEvent.ShowResult -> {
                val navController = findNavController()
                if (navController.currentDestination?.id == R.id.scanFragment) {
                    navController.navigate(ScanFragmentDirections.actionScanToResult(event.scanId))
                }
            }
            is ScanEvent.AskRetake -> {
                if (childFragmentManager.findFragmentByTag(LowConfidenceBottomSheet.TAG) == null) {
                    LowConfidenceBottomSheet.newInstance(event.reason, event.crop)
                        .show(childFragmentManager, LowConfidenceBottomSheet.TAG)
                }
            }
            ScanEvent.ImageError -> showMessage(R.string.scan_image_failed)
        }
    }

    // region Camera

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun updateCameraState() {
        if (_binding == null) return
        if (hasCameraPermission()) {
            binding.cameraState.isVisible = false
            binding.guideHint.isVisible = true
            binding.shutterButton.isEnabled = !viewModel.isAnalyzing.value
            startCamera()
            return
        }
        // Asked before and Android no longer shows the dialog: only system settings can grant it.
        val blocked = viewModel.permissionRequested &&
            !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        showCameraState(
            title = R.string.scan_permission_title,
            body = R.string.scan_permission_body,
            action = if (blocked) R.string.scan_permission_settings else R.string.scan_permission_allow,
        ) {
            if (blocked) openAppSettings() else requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun showCameraState(title: Int?, body: Int, action: Int, onAction: () -> Unit) {
        binding.guideHint.isVisible = false
        binding.cameraState.isVisible = true
        binding.cameraStateTitle.isVisible = title != null
        title?.let(binding.cameraStateTitle::setText)
        binding.cameraStateBody.setText(body)
        binding.cameraStateAction.setText(action)
        binding.cameraStateAction.setOnClickListener { onAction() }
        binding.shutterButton.isEnabled = false
    }

    private fun showCameraUnavailable() {
        if (_binding == null) return
        showCameraState(
            title = null,
            body = R.string.scan_camera_unavailable,
            action = R.string.scan_gallery,
            onAction = ::launchGallery,
        )
    }

    private fun startCamera() {
        if (cameraController != null) return
        val context = requireContext()
        val controller = LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            imageCaptureFlashMode = flashMode
        }
        cameraController = controller

        controller.initializationFuture.addListener({
            try {
                controller.initializationFuture.get()
                if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    if (controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        showCameraUnavailable()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Camera initialisation failed", e)
                showCameraUnavailable()
            }
        }, ContextCompat.getMainExecutor(context))

        controller.bindToLifecycle(viewLifecycleOwner)
        binding.preview.controller = controller

        controller.tapToFocusInfoState.observe(viewLifecycleOwner, ::showFocusState)
        binding.preview.previewStreamState.observe(viewLifecycleOwner) { state ->
            if (state == PreviewView.StreamState.STREAMING) renderFlashButton()
        }
    }

    private fun takePhoto() {
        val controller = cameraController ?: return
        if (viewModel.isAnalyzing.value) return
        val context = requireContext()
        val file = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }.let { File(it, CAPTURE_FILE) }
        val options = ImageCapture.OutputFileOptions.Builder(file).build()

        binding.shutterButton.isEnabled = false
        controller.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    _binding?.shutterButton?.isEnabled = true
                    viewModel.analyze(Uri.fromFile(file).toString())
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "Capture failed", exception)
                    if (_binding == null) return
                    binding.shutterButton.isEnabled = true
                    showMessage(R.string.scan_capture_failed)
                }
            },
        )
    }

    private fun cycleFlashMode() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        cameraController?.imageCaptureFlashMode = flashMode
        renderFlashButton()
    }

    private fun renderFlashButton() {
        val (icon, label) = when (flashMode) {
            ImageCapture.FLASH_MODE_AUTO -> R.drawable.ic_flash_auto to R.string.scan_flash_auto
            ImageCapture.FLASH_MODE_ON -> R.drawable.ic_flash_on to R.string.scan_flash_on
            else -> R.drawable.ic_flash_off to R.string.scan_flash_off
        }
        binding.flashButton.setIconResource(icon)
        binding.flashButton.contentDescription = getString(label)
        // Invisible (not gone) keeps the shutter centred on phones without a flash.
        binding.flashButton.visibility =
            if (cameraController?.cameraInfo?.hasFlashUnit() == true) View.VISIBLE else View.INVISIBLE
    }

    /** Focus ring at the tapped point (PreviewView coordinates; the ring shares its parent). */
    private fun showFocusState(info: TapToFocusInfo) {
        val ring = _binding?.focusRing ?: return
        when (info.focusState) {
            CameraController.TAP_TO_FOCUS_STARTED -> {
                val point = info.tapPoint ?: return
                ring.animate().cancel()
                ring.x = point.x - ring.width / 2f
                ring.y = point.y - ring.height / 2f
                ring.alpha = 1f
                ring.scaleX = FOCUS_START_SCALE
                ring.scaleY = FOCUS_START_SCALE
                ring.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(FOCUS_ANIM_MS).start()
            }
            CameraController.TAP_TO_FOCUS_FOCUSED,
            CameraController.TAP_TO_FOCUS_NOT_FOCUSED,
            CameraController.TAP_TO_FOCUS_FAILED,
            -> ring.animate().alpha(0f).setStartDelay(FOCUS_HIDE_DELAY_MS).setDuration(FOCUS_ANIM_MS).start()
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", requireContext().packageName, null),
        )
        startActivity(intent)
    }

    // endregion

    private fun launchGallery() {
        if (viewModel.isAnalyzing.value) return
        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun showMessage(message: Int) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
            .setAnchorView(binding.controls)
            .show()
    }

    override fun onDestroyView() {
        cameraController = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val TAG = "ScanFragment"
        const val STATE_FLASH_MODE = "flash_mode"
        const val CAPTURE_DIR = "capture"
        const val CAPTURE_FILE = "capture.jpg"
        const val FOCUS_START_SCALE = 1.3f
        const val FOCUS_ANIM_MS = 200L
        const val FOCUS_HIDE_DELAY_MS = 500L
    }
}
