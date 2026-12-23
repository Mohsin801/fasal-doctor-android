package pk.fasaldoctor.app.presentation.map

import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.text.HtmlCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.databinding.FragmentOutbreakMapBinding
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictShape
import pk.fasaldoctor.app.domain.model.OutbreakPeriod
import pk.fasaldoctor.app.domain.model.Ring
import pk.fasaldoctor.app.presentation.district.DistrictChooser
import pk.fasaldoctor.app.presentation.district.districtName

/**
 * Outbreak map: OpenStreetMap tiles (osmdroid, no API key) with each district coloured by the
 * number of disease reports in the chosen period. Tapping a district opens its counts
 * ([DistrictDetailBottomSheet]). The counts come from a few weekly Firestore documents.
 */
@AndroidEntryPoint
class OutbreakMapFragment : Fragment() {

    private var _binding: FragmentOutbreakMapBinding? = null
    private val binding get() = _binding!!

    private val viewModel: OutbreakMapViewModel by viewModels()

    private val districtChooser = DistrictChooser(this) { viewModel.setMyDistrict(it) }

    private var mapView: MapView? = null
    private val polygons = mutableMapOf<String, MutableList<Polygon>>()
    private var shapesByCode: Map<String, DistrictShape> = emptyMap()
    private var centredOnDistrict = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        OsmConfig.init(requireContext())
        _binding = FragmentOutbreakMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // No bottom bar here: the map runs under the navigation bar, its overlays pad for it.
        binding.mapOverlay.applySystemBarsPadding(bottom = true)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_refresh) viewModel.refresh()
            item.itemId == R.id.action_refresh
        }
        binding.changeDistrictButton.setOnClickListener { districtChooser.show() }
        binding.statusRetry.setOnClickListener { viewModel.refresh() }
        binding.attribution.text = HtmlCompat.fromHtml(getString(R.string.map_attribution), HtmlCompat.FROM_HTML_MODE_COMPACT)
        binding.attribution.movementMethod = LinkMovementMethod.getInstance()

        setupChips()
        setupLegend()
        setupMap()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.shapes.filterNotNull().collect(::addDistricts) }
                launch { viewModel.myDistrict.collect(::renderMyDistrict) }
                launch {
                    combine(viewModel.counts, viewModel.filter, viewModel.myDistrict) { c, f, d -> Triple(c, f, d) }
                        .collect { (counts, filter, district) -> render(counts, filter, district) }
                }
            }
        }
    }

    private fun setupChips() {
        val filters = mapOf(
            R.id.chip_all to MapFilter.ALL,
            R.id.chip_wheat to MapFilter.WHEAT,
            R.id.chip_cotton to MapFilter.COTTON,
            R.id.chip_brown_rust to MapFilter.BROWN_RUST,
            R.id.chip_yellow_rust to MapFilter.YELLOW_RUST,
            R.id.chip_leaf_curl to MapFilter.LEAF_CURL,
            R.id.chip_blight to MapFilter.BACTERIAL_BLIGHT,
        )
        binding.filterChips.check(filters.entries.first { it.value == viewModel.filter.value }.key)
        binding.filterChips.setOnCheckedStateChangeListener { _, ids ->
            ids.firstOrNull()?.let { filters[it] }?.let(viewModel::setFilter)
        }

        binding.periodChips.check(
            if (viewModel.period.value == OutbreakPeriod.LAST_90_DAYS) R.id.chip_90_days else R.id.chip_30_days
        )
        binding.periodChips.setOnCheckedStateChangeListener { _, ids ->
            when (ids.firstOrNull()) {
                R.id.chip_30_days -> viewModel.setPeriod(OutbreakPeriod.LAST_30_DAYS)
                R.id.chip_90_days -> viewModel.setPeriod(OutbreakPeriod.LAST_90_DAYS)
            }
        }
    }

    private fun setupLegend() {
        val rows = listOf(
            binding.legend1 to (1 to "1"),
            binding.legend2 to (2 to "2–4"),
            binding.legend3 to (5 to "5–9"),
            binding.legend4 to (10 to "10+"),
        )
        for ((row, value) in rows) {
            val (count, label) = value
            row.swatch.setBackgroundColor(ContextCompat.getColor(requireContext(), levelColor(count)))
            row.label.text = label
        }
    }

    private fun setupMap() {
        val map = MapView(requireContext()).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setTilesScaledToDpi(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = MIN_ZOOM
            maxZoomLevel = MAX_ZOOM
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitDouble(PAKISTAN_LIMIT)
            controller.setZoom(START_ZOOM)
            controller.setCenter(PAKISTAN_CENTRE)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        binding.mapContainer.addView(map, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        binding.zoomIn.setOnClickListener { map.controller.zoomIn() }
        binding.zoomOut.setOnClickListener { map.controller.zoomOut() }
        mapView = map
    }

    /** One polygon overlay per part of each district, created once; [render] only recolours them. */
    private fun addDistricts(shapes: List<DistrictShape>) {
        val map = mapView ?: return
        if (polygons.isNotEmpty()) return
        shapesByCode = shapes.associateBy { it.district.code }
        for (shape in shapes) {
            val parts = polygons.getOrPut(shape.district.code) { mutableListOf() }
            for (part in shape.polygons) {
                val polygon = Polygon(map).apply {
                    setPoints(part.outer.toGeoPoints())
                    if (part.holes.isNotEmpty()) setHoles(part.holes.map { it.toGeoPoints() })
                    setInfoWindow(null)
                    setOnClickListener { _, _, _ ->
                        openDistrict(shape.district.code)
                        true
                    }
                }
                parts += polygon
                map.overlayManager.add(polygon)
            }
        }
        render(viewModel.counts.value, viewModel.filter.value, viewModel.myDistrict.value)
        viewModel.myDistrict.value?.let(::centreOn)
    }

    private fun render(counts: CountsState, filter: MapFilter, myDistrict: District?) {
        val b = _binding ?: return
        val loaded = (counts as? CountsState.Loaded)?.counts
        var reports = 0
        var districts = 0
        val context = requireContext()
        val outline = ContextCompat.getColor(context, R.color.outbreak_outline)
        val highlight = MaterialColors.getColor(b.root, androidx.appcompat.R.attr.colorPrimary)
        val density = resources.displayMetrics.density

        for ((code, parts) in polygons) {
            val n = loaded?.total(code) { it in filter.labels } ?: 0
            if (n > 0) {
                reports += n
                districts++
            }
            val fill = ContextCompat.getColor(context, levelColor(n))
            val mine = code == myDistrict?.code
            for (p in parts) {
                p.fillPaint.color = fill
                p.outlinePaint.color = if (mine) highlight else outline
                p.outlinePaint.strokeWidth = (if (mine) 3f else 1f) * density
            }
        }
        mapView?.invalidate()

        b.statusProgress.isVisible = counts is CountsState.Loading
        b.statusRetry.isVisible = counts is CountsState.Failed
        b.statusText.text = when {
            counts is CountsState.Loading -> getString(R.string.map_loading)
            counts is CountsState.Failed -> getString(R.string.map_failed)
            reports == 0 -> getString(R.string.map_empty)
            else -> getString(R.string.map_summary, reports, districts)
        }
        mapView?.contentDescription = b.statusText.text
    }

    private fun renderMyDistrict(district: District?) {
        val b = _binding ?: return
        b.myDistrict.text = district?.let { getString(R.string.map_my_district, requireContext().districtName(it)) }
            ?: getString(R.string.map_my_district_none)
        b.changeDistrictButton.setText(if (district == null) R.string.action_set_district else R.string.action_change)
        if (district != null && polygons.isNotEmpty()) centreOn(district)
    }

    /** Zooms to the user's district once per screen, so a farmer sees their area first. */
    private fun centreOn(district: District) {
        if (centredOnDistrict) return
        val shape = shapesByCode[district.code] ?: return
        val map = mapView ?: return
        centredOnDistrict = true
        val box = BoundingBox(
            shape.polygons.maxOf { it.maxLat } + DISTRICT_MARGIN,
            shape.polygons.maxOf { it.maxLon } + DISTRICT_MARGIN,
            shape.polygons.minOf { it.minLat } - DISTRICT_MARGIN,
            shape.polygons.minOf { it.minLon } - DISTRICT_MARGIN,
        )
        map.post { map.zoomToBoundingBox(box, false) }
    }

    private fun openDistrict(code: String) {
        if (childFragmentManager.findFragmentByTag(DistrictDetailBottomSheet.TAG) != null) return
        DistrictDetailBottomSheet().apply { arguments = bundleOf(DistrictDetailBottomSheet.ARG_CODE to code) }
            .show(childFragmentManager, DistrictDetailBottomSheet.TAG)
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        mapView?.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        mapView?.onDetach()
        mapView = null
        polygons.clear()
        centredOnDistrict = false
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val MIN_ZOOM = 5.0
        private const val MAX_ZOOM = 12.0
        private const val START_ZOOM = 5.6
        private const val DISTRICT_MARGIN = 0.6
        private val PAKISTAN_CENTRE = GeoPoint(30.2, 69.4)
        private val PAKISTAN_LIMIT = BoundingBox(37.6, 78.2, 23.2, 60.4)

        /** Report buckets: none, 1, 2-4, 5-9, 10 or more (the legend shows the same). */
        fun levelColor(count: Int): Int = when {
            count <= 0 -> R.color.outbreak_level_0
            count == 1 -> R.color.outbreak_level_1
            count < 5 -> R.color.outbreak_level_2
            count < 10 -> R.color.outbreak_level_3
            else -> R.color.outbreak_level_4
        }
    }
}

private fun Ring.toGeoPoints(): List<GeoPoint> = List(size) { i -> GeoPoint(lats[i], lons[i]) }
