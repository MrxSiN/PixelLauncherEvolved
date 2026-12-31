package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.PersistableBundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceInbox
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlancePush

/**
 * Plugins for At a Glance ([GlanceInbox]): the key other apps send cards with, how to send one from
 * Tasker, MacroDroid or Home Assistant ready to paste, a card to try it with, and the apps that asked by name.
 */
internal class GlancePluginsSheet(private val ui: GlanceUi, private val isOn: (id: String) -> Boolean) {

    private val context = ui.context
    private val key = TextView(context)
    private val recipe = TextView(context)
    private val apps = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var tool = 0

    fun show() {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), 0, dp(24f), 0)
            addView(keyCard())
            addView(heading(R.string.glance_plugins_send))
            addView(GlanceButtonGroup(context, TOOLS.map { ui.string(it) }, 0) { tool = it; fill() })
            addView(recipe.apply {
                ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                setTextIsSelectable(true)
                background = Surface(context, ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context), dp(20f).toFloat()).drawable
                setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            }, below(8f))
            addView(LinearLayout(context).apply {
                addView(button(R.string.glance_plugins_copy, ExpressiveRole.SECONDARY_CONTAINER, ExpressiveRole.ON_SURFACE) { copy(recipe.text) }, half(0f))
                addView(button(R.string.glance_plugins_test, ExpressiveRole.PRIMARY, ExpressiveRole.ON_PRIMARY) { test() }, half(8f))
            }, below(8f))
            addView(apps)
        }
        fill()
        ExpressiveDialog(context)
            .icon(ui.drawable(R.drawable.ic_scene_plugin))
            .title(ui.string(R.string.glance_plugins_title))
            .message(ui.string(R.string.glance_plugins_message))
            .content(body)
            .dismiss(context.getString(android.R.string.ok))
            .show()
    }

    /** The key, large, on the tertiary colour: a tap copies it. */
    private fun keyCard() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Surface(context, ExpressiveRole.TERTIARY_CONTAINER.of(context), dp(28f).toFloat()).drawable
        setPadding(dp(16f), dp(16f), dp(16f), dp(12f))
        val ink = ExpressiveRole.ON_TERTIARY_CONTAINER.of(context)
        addView(TextView(context).apply {
            text = ui.string(R.string.glance_plugins_key)
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            setTextColor(ink)
        })
        addView(key.apply {
            ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
            setTextColor(ink)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(10f))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(LinearLayout(context).apply {
            addView(button(R.string.glance_plugins_copy_key, ExpressiveRole.ON_TERTIARY_CONTAINER, ExpressiveRole.TERTIARY_CONTAINER) { copy(key.text) }, half(0f))
            addView(button(R.string.glance_plugins_new_key, null, ExpressiveRole.ON_TERTIARY_CONTAINER) {
                ExpressiveDialog(context).title(ui.string(R.string.glance_plugins_new_key)).message(ui.string(R.string.glance_plugins_new_key_message))
                    .dismiss(context.getString(android.R.string.cancel))
                    .confirm(ui.string(R.string.glance_plugins_new_key)) { GlanceInbox.newKey(context); fill() }.show()
            }, half(8f))
        })
    }

    private fun fill() {
        val value = GlanceInbox.key(context)
        key.text = value
        val launcher = context.packageName
        recipe.text = when (tool) {
            0, 1 -> ui.string(
                if (tool == 0) R.string.glance_plugins_tasker else R.string.glance_plugins_macrodroid, GlancePush.ACTION, launcher,
                "${GlancePush.SCHEME}://${GlancePush.AUTOMATION}?key=$value&title=Laundry&text=20 minutes left&progress=70",
            )
            else -> ui.string(
                R.string.glance_plugins_home_assistant,
                "message: command_broadcast_intent\ndata:\n  intent_package_name: $launcher\n  intent_action: ${GlancePush.ACTION}\n" +
                    "  intent_extras: \"key:$value,category:home,title:Home,items:Door=Closed;Humidity=46%\"",
            )
        }
        apps.removeAllViews()
        val asked = GlanceInbox.apps(context)
        if (asked.isEmpty()) return
        apps.addView(heading(R.string.glance_plugins_apps))
        for ((app, allowed) in asked) apps.addView(appRow(app, allowed), below(4f))
    }

    private fun appRow(app: String, allowed: Boolean) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val name = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)) } }.getOrDefault(app)
        addView(TextView(context).apply {
            text = name
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(button(
            if (allowed) R.string.glance_plugins_block else R.string.glance_plugins_allow,
            if (allowed) null else ExpressiveRole.PRIMARY, if (allowed) ExpressiveRole.PRIMARY else ExpressiveRole.ON_PRIMARY,
        ) { GlanceInbox.allow(context, app, !allowed); fill() })
    }

    /** The recipe's own card, straight into the inbox: what it will look like. */
    private fun test() {
        val home = tool == 2
        val card = if (home) "smart_home" else "automation"
        if (!isOn(card)) return say(ui.string(R.string.glance_plugins_test_off, ui.string(if (home) R.string.scene_home_title else R.string.scene_automation_title)))
        val values = if (home) mapOf(GlancePush.CATEGORY to GlancePush.HOME, GlancePush.TITLE to "Home", GlancePush.ITEMS to "Door=Closed;Humidity=46%")
        else mapOf(GlancePush.TITLE to "Laundry", GlancePush.TEXT to "20 minutes left", GlancePush.PROGRESS to "70")
        GlanceInbox.accept(context) { (values + (GlancePush.ID to "test") + (GlancePush.MINUTES to "2"))[it] }
        say(ui.string(R.string.glance_plugins_test_sent))
    }

    private fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    /** The system shows its own note that something was copied; as the text holds the key, without the text. */
    private fun copy(text: CharSequence) {
        val clip = ClipData.newPlainText(ui.string(R.string.glance_plugins_title), text)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    private fun button(label: Int, fill: ExpressiveRole?, ink: ExpressiveRole, onClick: () -> Unit): View = TextView(context).apply {
        text = ui.string(label)
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        ExpressiveType.LABEL_LARGE.applyTo(this, ink)
        setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        background = Surface(context, fill?.of(context) ?: 0, dp(24f).toFloat()).drawable
        isClickable = true
        isFocusable = true
        accessibilityDelegate = ButtonRole
        setOnClickListener { onClick() }
        GlanceMotion.pressable(this, 0.95f)
    }

    private object ButtonRole : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = android.widget.Button::class.java.name
        }
    }

    private fun heading(text: Int) = TextView(context).apply {
        this.text = ui.string(text)
        ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
        isAccessibilityHeading = true
        setPadding(dp(4f), dp(20f), 0, dp(10f))
    }

    private fun half(start: Float) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(start) }
    private fun below(top: Float) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun dp(value: Float) = context.dpOf(value)

    private companion object {
        val TOOLS = listOf(R.string.glance_plugins_tool_tasker, R.string.glance_plugins_tool_macrodroid, R.string.glance_plugins_tool_home)
    }
}
