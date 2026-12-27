package com.homestack.app

import android.content.ComponentName
import android.content.Context
import java.net.URI
import kotlin.math.roundToInt

/** The dashboard and the stack's apps, each opened from its own icon: `path` is where the stack serves it. */
enum class StackApp(val label: String, val path: String, val background: Int, val accent: Int) {
    Dashboard("Dashboard", "/", 0xFF1D2021.toInt(), 0xFF83A598.toInt()),
    Calendar("Calendar", "/calendar/", 0xFF1D2021.toInt(), 0xFF8EC07C.toInt()),
    Library("Library", "/library/", 0xFF141210.toInt(), 0xFFD4B36A.toInt()),
    Situation("Situation", "/situation/", 0xFF1A1A1A.toInt(), 0xFFFFB020.toInt()),
    Tapes("Tapes", "/music/", 0xFF282828.toInt(), 0xFFFE8019.toInt());

    /** Its icon on the home screen, and what it opens. */
    fun component(context: Context) = ComponentName(context, "${context.packageName}.${name}Activity")
}

/**
 * Where the stack is. Its Tailscale address works at home and away and has a real certificate, and
 * one address keeps one sign-in and one offline copy of each app.
 */
object Stack {
    const val DEFAULT_ADDRESS = "https://raspberrypi.tail4dd650.ts.net:8443"
    private const val PREFS = "stack"
    private const val KEY_ADDRESS = "address"

    fun address(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ADDRESS, null) ?: DEFAULT_ADDRESS

    fun setAddress(context: Context, address: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ADDRESS, normalize(address)).apply()
    }

    /** "pi.example.ts.net:8443/" → "https://pi.example.ts.net:8443". */
    fun normalize(address: String): String {
        val trimmed = address.trim().trimEnd('/')
        return if ("://" in trimmed) trimmed else "https://$trimmed"
    }

    fun url(address: String, app: StackApp): String = address.trimEnd('/') + app.path

    /** The stack's page at `path`; null if that would lead anywhere else. */
    fun page(address: String, path: String): String? = (address.trimEnd('/') + path).takeIf { isStack(address, it) }

    /** The app a page of the stack's belongs to; the dashboard, if none of the others. */
    fun owner(path: String): StackApp =
        StackApp.entries.firstOrNull { it != StackApp.Dashboard && "${path.trimEnd('/')}/".startsWith(it.path) } ?: StackApp.Dashboard

    /** Whether a link stays in the app: the stack's own scheme, host and port. Anything else opens in the browser. */
    fun isStack(address: String, url: String): Boolean {
        val stack = runCatching { URI(address) }.getOrNull() ?: return false
        val link = runCatching { URI(url) }.getOrNull() ?: return false
        return link.scheme.equals(stack.scheme, ignoreCase = true) &&
            link.host.equals(stack.host, ignoreCase = true) &&
            port(link) == port(stack)
    }

    private fun port(uri: URI): Int = when {
        uri.port != -1 -> uri.port
        uri.scheme.equals("http", ignoreCase = true) -> 80
        else -> 443
    }
}

/**
 * A CSS colour as a page reports it ("#rrggbb", "#rgb", "rgb(r, g, b)" or "rgba(r, g, b, a)"), as
 * an opaque ARGB colour; null for anything else, and for a transparent one (the page has no colour
 * of its own there).
 */
fun parseCssColor(css: String?): Int? {
    val text = css?.trim()?.lowercase() ?: return null
    HEX.matchEntire(text)?.let { match ->
        val digits = match.groupValues[1].let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }
        return (0xFF000000 or digits.toLong(16)).toInt()
    }
    RGB.matchEntire(text)?.let { match ->
        if (match.groupValues[4].isNotEmpty() && match.groupValues[4].toFloat() == 0f) return null
        val (r, g, b) = match.groupValues.subList(1, 4).map { it.toFloat().roundToInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    return null
}

private val HEX = Regex("#([0-9a-f]{3}|[0-9a-f]{6})")
private val RGB = Regex("""rgba?\(\s*([\d.]+)[\s,]+([\d.]+)[\s,]+([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)""")
