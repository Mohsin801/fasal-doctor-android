package pk.fasaldoctor.app.core.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.text.HtmlCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.presentation.assistant.showChatText
import java.io.File
import java.nio.ByteBuffer

/** Bare activity with the app theme, so layouts inflate through AppCompat's Material view inflater. */
class UrduTestActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_FasalDoctor)
        super.onCreate(savedInstanceState)
    }
}

/**
 * Renders every screen in Urdu with real Android text layout (Robolectric native graphics) and fails
 * if any Nastaliq ink is cut off at a TextView's edge, on any side.
 *
 * Runs on API 34 and API 37 (where useBoundsForWidth is on by default) against the Urdu theme:
 * patched font metrics, an invisible shadow that widens the text clip, and side padding.
 *
 * Each TextView is drawn twice inside a clip of its own bounds (as its parent clips it), once with
 * magenta text and once with transparent text: the pixels that differ are the visible ink. Its
 * bounding box must match the ink box of the same text Layout drawn with no clip at all.
 *
 * Set the URDU_RENDER_DIR environment variable to also save a PNG of each screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34, 37], qualifiers = "ur-w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class UrduTextClippingTest {

    private lateinit var activity: UrduTestActivity
    private val problems = mutableListOf<String>()
    private var checked = 0

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(UrduTestActivity::class.java).setup().get()
    }

    @Test
    fun urduTextIsNeverClipped() {
        for ((name, layout) in LAYOUTS) {
            for (mode in Mode.entries) {
                val root = FrameLayout(activity).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
                LayoutInflater.from(activity).inflate(layout, root, true)
                prepare(root, mode)
                // Chat bubbles are styled from their own script in code (Nastaliq + overhang padding for Urdu).
                CHAT_BUBBLES[name]?.let { overhang ->
                    val message = root.findViewById<TextView>(R.id.message)
                    message.showChatText(message.text.toString(), overhangPadding = overhang)
                }
                val fullScreen = name in FULL_SCREENS
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(SCREEN_W, View.MeasureSpec.EXACTLY),
                    if (fullScreen) View.MeasureSpec.makeMeasureSpec(SCREEN_H, View.MeasureSpec.EXACTLY)
                    else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                scrollTextIntoView(root)
                saveScreen(root, "${name}_$mode")
                checkTree(root, "$name/$mode")
            }
        }
        checkDialogs()
        println("UrduTextClippingTest: checked $checked text views")
        assertTrue("Clipped Urdu text:\n" + problems.joinToString("\n"), problems.isEmpty())
        assertTrue("no text views were checked", checked > 100)
    }

    private fun checkDialogs() {
        val dialogs = listOf(
            MaterialAlertDialogBuilder(activity).setTitle(R.string.dialog_theme_title)
                .setSingleChoiceItems(arrayOf(s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)), 0, null)
                .setNegativeButton(R.string.action_cancel, null),
            MaterialAlertDialogBuilder(activity).setTitle(R.string.dialog_language_title)
                .setSingleChoiceItems(arrayOf(s(R.string.language_urdu), s(R.string.language_english)), 0, null)
                .setNegativeButton(R.string.action_cancel, null),
            MaterialAlertDialogBuilder(activity).setTitle(R.string.district_dialog_title)
                .setMessage(R.string.district_dialog_body)
                .setPositiveButton(R.string.district_use_location, null)
                .setNeutralButton(R.string.district_choose_list, null)
                .setNegativeButton(R.string.action_cancel, null),
            // Settings > Credits and licences: Urdu lines with English dataset names and links.
            MaterialAlertDialogBuilder(activity).setTitle(R.string.settings_credits)
                .setMessage(HtmlCompat.fromHtml(s(R.string.credits_body), HtmlCompat.FROM_HTML_MODE_LEGACY))
                .setPositiveButton(R.string.action_close, null),
            MaterialAlertDialogBuilder(activity).setTitle(STRESS).setMessage(STRESS_LONG)
                .setPositiveButton(STRESS, null).setNegativeButton(R.string.action_cancel, null),
        )
        dialogs.forEachIndexed { i, builder ->
            val dialog: AlertDialog = builder.show()
            val decor = dialog.window!!.decorView
            decor.layoutDirection = View.LAYOUT_DIRECTION_RTL
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(SCREEN_W * 9 / 10, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
            scrollTextIntoView(decor)
            saveScreen(decor, "dialog_$i")
            checkTree(decor, "dialog_$i")
            dialog.dismiss()
        }
    }

    private fun prepare(root: View, mode: Mode) {
        walk(root) { v ->
            if (v is MaterialToolbar && v.title.isNullOrEmpty()) v.title = s(R.string.title_result)
            if (v.visibility == View.GONE) v.visibility = View.VISIBLE
        }
        walk(root) { v ->
            if (v !is TextView || v is com.google.android.material.button.MaterialButton && v.text.isNullOrEmpty()) return@walk
            if (isSkipped(v)) return@walk
            // Views filled in code start empty: give them real content.
            if (v.text.isNullOrEmpty()) v.text = DYNAMIC_TEXT[idName(v)] ?: REAL_TITLE
            // Buttons, chips and one- or two-line labels hold short text by design.
            if (mode != Mode.REAL) v.text = if (v.maxLines in 1..2 || v is android.widget.Button) STRESS else STRESS_LONG
            if (mode == Mode.BOLD) v.setTypeface(v.typeface, Typeface.BOLD)
        }
    }

    /**
     * A TextView scrolls single-line text into view in onPreDraw, which only runs when attached to a
     * real window. Chips need it: their right-aligned RTL text sits on a very wide layout.
     */
    private fun scrollTextIntoView(root: View) = walk(root) { v -> if (v is TextView) v.onPreDraw() }

    private fun checkTree(root: View, where: String) {
        walk(root) { v ->
            if (v is TextView && !isSkipped(v) && v.visibility == View.VISIBLE && v.width > 0 && v.height > 0 &&
                !v.text.isNullOrEmpty() && v.layout != null
            ) check(v, where)
        }
    }

    /**
     * Text fields scroll the user's own input sideways by design (email and password are Latin), and
     * TextInputLayout's prefix/suffix views are unused (hidden), so none of them hold app text.
     */
    private fun isSkipped(v: TextView) = v is android.widget.EditText || idName(v) in SKIPPED_IDS

    private fun check(v: TextView, where: String) {
        val layout = v.layout
        val full = layoutInkBox(v) ?: return
        val visible = visibleInkBox(v) ?: Box(0, 0, 0, 0)
        checked++
        val cutW = full.width - visible.width
        val cutH = full.height - visible.height
        if (cutW > TOLERANCE_PX || cutH > TOLERANCE_PX) {
            problems += "$where ${v.javaClass.simpleName}#${idName(v)} '${v.text.toString().take(30)}' " +
                "lost ${cutW}px width / ${cutH}px height (text ${v.textSize.toInt()}px, ${layout.lineCount} lines, " +
                "padding ${v.paddingStart}/${v.paddingEnd}px, shadow ${v.shadowRadius}px)"
        }
    }

    /** Ink box of the text Layout drawn with no clipping (translation does not matter, only size). */
    private fun layoutInkBox(v: TextView): Box? {
        val layout = v.layout
        val margin = (v.textSize * 3).toInt()
        // Single-line views (chips) lay out on a very wide canvas; draw only where the lines are.
        val left = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }.toInt()
        val right = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }.toInt()
        val bmp = Bitmap.createBitmap(right - left + 2 * margin, layout.height + 2 * margin, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bmp).apply { translate((margin - left).toFloat(), margin.toFloat()) }
        val oldColor = v.paint.color
        v.paint.color = Color.BLACK
        layout.draw(canvas)
        v.paint.color = oldColor
        return inkBox(bmp) { it != 0 }
    }

    /** Ink box of the text as the view really draws it, clipped to the view's bounds. */
    private fun visibleInkBox(v: TextView): Box? {
        val colors = v.textColors
        val withText = renderClipped(v, Color.MAGENTA)
        val without = renderClipped(v, Color.TRANSPARENT)
        v.setTextColor(colors)
        val a = IntArray(withText.width * withText.height).also { withText.getPixels(it, 0, withText.width, 0, 0, withText.width, withText.height) }
        val b = IntArray(without.width * without.height).also { without.getPixels(it, 0, without.width, 0, 0, without.width, without.height) }
        var box: Box? = null
        for (i in a.indices) if (a[i] != b[i]) box = (box ?: Box(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1)).add(i % withText.width, i / withText.width)
        return box
    }

    private fun renderClipped(v: TextView, color: Int): Bitmap {
        v.setTextColor(color)
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        // A parent translates by the child's scroll before drawing it (single-line text scrolls).
        val canvas = Canvas(bmp).apply { translate(-v.scrollX.toFloat(), -v.scrollY.toFloat()) }
        v.draw(canvas)
        return bmp
    }

    private fun inkBox(bmp: Bitmap, isInk: (Int) -> Boolean): Box? {
        val buffer = ByteBuffer.allocate(bmp.rowBytes * bmp.height).also { bmp.copyPixelsToBuffer(it) }.array()
        var box: Box? = null
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            if (isInk(buffer[y * bmp.rowBytes + x].toInt())) box = (box ?: Box(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1)).add(x, y)
        }
        return box
    }

    private fun saveScreen(root: View, name: String) {
        val dir = System.getenv("URDU_RENDER_DIR") ?: return
        val bmp = Bitmap.createBitmap(root.width, root.height.coerceIn(1, 8000), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        root.draw(Canvas(bmp))
        val sdk = android.os.Build.VERSION.SDK_INT
        File(dir).mkdirs()
        File(dir, "api${sdk}_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun walk(v: View, f: (View) -> Unit) {
        f(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), f)
    }

    private fun idName(v: View): String =
        if (v.id == View.NO_ID) "-" else runCatching { v.resources.getResourceEntryName(v.id) }.getOrDefault("?")

    private fun s(id: Int) = activity.getString(id)

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left + 1
        val height get() = bottom - top + 1
        fun add(x: Int, y: Int) = Box(minOf(left, x), minOf(top, y), maxOf(right, x), maxOf(bottom, y))
    }

    private enum class Mode { REAL, STRESS, BOLD }

    private companion object {
        const val SCREEN_W = 1233 // 411dp at xxhdpi
        const val SCREEN_H = 2673 // 891dp
        const val TOLERANCE_PX = 1

        // Starts with گ (strokes overhang the start), has the tallest (کیمیکل) and deepest
        // (بیکٹیریا) words the app uses, and ends with نظر (tail overhangs the end).
        const val STRESS = "گندم کیمیکل بیکٹیریا نظر"
        const val STRESS_LONG = "گندم کی کنگی کیمیکل سفید مکھی لکھی ہدایات دیکھیں بیکٹیریا کیجیے گیا ہر نظر " +
            "گندم کیمیکل کی بیکٹیریائی بیماری گچھا کھجور ڈاکٹر پھر"
        const val REAL_TITLE = "گندم کی کنگی (غالباً پیلی کنگی)"

        val DYNAMIC_TEXT = mapOf(
            "disease_name" to REAL_TITLE,
            "other_name" to "Puccinia striiformis",
            "summary" to "یہ پھپھوندی کی بیماری ہے جس سے پتوں پر پیلی دھاریاں بنتی ہیں۔",
            "chip_crop" to "گندم",
            "chip_status" to "بیماری",
            "confidence_value" to "۸۷٪",
            "section_title" to "علامات",
            "section_body" to "سفید مکھی کی تعداد زرعی افسر کی ہدایات کے مطابق دیکھیں اور کیمیکل لکھی مقدار میں چھڑکیں۔",
            "tip_text" to "پتے کو قریب سے اور روشنی میں تصویر لیں۔",
            "sheet_title" to "گندم کا پتہ پہچانا نہیں گیا",
            "sheet_body" to "کیمیکل اسپرے سے پہلے دوبارہ تصویر لیں۔",
            "header_title" to "فصل ڈاکٹر میں خوش آمدید",
            "header_body" to "اپنا اسکین ریکارڈ محفوظ رکھنے کے لیے سائن ان کریں، یا مہمان کے طور پر جاری رکھیں۔",
            "name" to "مہمان کسان",
            "email" to "farmer@example.com",
            "provider_chip" to "گوگل اکاؤنٹ",
            "verify_body" to "ہم نے farmer@example.com پر ایک لنک بھیجا ہے۔ اس پر ٹیپ کریں، پھر یہاں واپس آئیں۔",
            "sent_body" to "اگر farmer@example.com کا اکاؤنٹ موجود ہے تو پاس ورڈ بدلنے کا لنک بھیج دیا گیا ہے۔",
            "my_district" to "آپ کا ضلع: ٹوبہ ٹیک سنگھ",
            "status_text" to "رپورٹیں: 12 · اضلاع: 3 · تفصیل کے لیے ضلع پر ٹیپ کریں۔",
            "title" to "ڈیرہ غازی خان",
            "province" to "خیبر پختونخوا",
            "period" to "پچھلے 30 دنوں کی رپورٹیں",
            "disease" to "بیکٹیریائی جھلساؤ",
            "count" to "12 رپورٹیں",
            "label" to "2–4",
            "attribution" to "© OpenStreetMap contributors · Boundaries: geoBoundaries",
            "message" to "گندم کی کنگی کے لیے کھیت کو صاف رکھیں اور اسپرے سے پہلے مقامی زرعی افسر سے مشورہ کریں۔",
            "context_title" to REAL_TITLE,
            "remaining" to "آج 18 سوال باقی ہیں",
        )

        val SKIPPED_IDS = setOf("textinput_prefix_text", "textinput_suffix_text")

        val LAYOUTS = linkedMapOf(
            "main" to R.layout.activity_main,
            "home" to R.layout.fragment_home,
            "scan" to R.layout.fragment_scan,
            "result" to R.layout.fragment_result,
            "history" to R.layout.fragment_history,
            "assistant" to R.layout.fragment_assistant,
            "profile" to R.layout.fragment_profile,
            "settings" to R.layout.fragment_settings,
            "onboarding" to R.layout.fragment_onboarding,
            "onboarding_page" to R.layout.item_onboarding_page,
            "low_confidence_sheet" to R.layout.bottom_sheet_low_confidence,
            "history_item" to R.layout.item_history_scan,
            "recent_scan_item" to R.layout.item_recent_scan,
            "tip_item" to R.layout.item_tip,
            "result_section" to R.layout.view_result_section,
            "setting_row" to R.layout.item_setting_row,
            "tip_row" to R.layout.view_tip_row,
            "login" to R.layout.fragment_login,
            "register" to R.layout.fragment_register,
            "forgot_password" to R.layout.fragment_forgot_password,
            "auth_header" to R.layout.view_auth_header,
            "outbreak_map" to R.layout.fragment_outbreak_map,
            "district_sheet" to R.layout.bottom_sheet_district,
            "district_count_item" to R.layout.item_district_count,
            "district_picker" to R.layout.bottom_sheet_district_picker,
            "district_item" to R.layout.item_district,
            "legend_row" to R.layout.view_legend_row,
            "chat_user_item" to R.layout.item_chat_user,
            "chat_bot_item" to R.layout.item_chat_bot,
            "chat_typing_item" to R.layout.item_chat_typing,
            "chat_notice_item" to R.layout.item_chat_notice,
            "suggestion_chip" to R.layout.item_suggestion_chip,
        )
        /** Chat bubble layouts and whether their text view gets the Urdu overhang padding. */
        val CHAT_BUBBLES = mapOf("chat_user_item" to false, "chat_bot_item" to true)

        val FULL_SCREENS = setOf(
            "main", "home", "scan", "history", "assistant", "profile", "settings", "onboarding",
            "login", "register", "forgot_password", "outbreak_map",
        )
    }
}
