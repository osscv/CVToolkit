package cv.toolkit.imaging

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory

// Edits SVG code as text, so comments, spacing and unknown parts of a file stay as they are.

private const val ATTRIBUTES = """(?:[^>"']+|"[^"]*"|'[^']*')*+"""

private val openingSvg = Regex("""<!--[\s\S]*?-->|<svg(?=[\s/>])$ATTRIBUTES>""")
private val attribute = Regex("""([\w:.-]+)\s*=\s*("[^"]*"|'[^']*')""")

/** Where the outermost svg tag is, skipping any that are commented out. */
private fun rootTag(code: String): IntRange? =
    openingSvg.findAll(code).firstOrNull { !it.value.startsWith("<!--") }?.range

fun svgAttribute(code: String, name: String): String? {
    val tag = rootTag(code) ?: return null
    return attribute.findAll(code.substring(tag)).firstOrNull { it.groupValues[1] == name }?.groupValues?.get(2)?.drop(1)?.dropLast(1)
}

/** Changes, adds or (when [value] is blank) removes an attribute of the outermost svg tag only. */
fun withSvgAttribute(code: String, name: String, value: String): String {
    val range = rootTag(code) ?: return code
    val tag = code.substring(range)
    val old = attribute.findAll(tag).firstOrNull { it.groupValues[1] == name }
    val text = "$name=\"${value.trim().replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")}\""
    val changed = when {
        value.isBlank() && old == null -> tag
        value.isBlank() -> tag.substring(0, old!!.range.first).trimEnd() + tag.substring(old.range.last + 1)
        old != null -> tag.replaceRange(old.range, text)
        else -> "<svg $text" + tag.removePrefix("<svg")
    }
    return code.replaceRange(range, changed)
}

/** Puts [element] in as the last, topmost shape. */
fun withSvgElement(code: String, element: String): String {
    val end = code.lastIndexOf("</svg>")
    if (end >= 0) return code.substring(0, end).trimEnd() + "\n  $element\n" + code.substring(end)
    val tag = rootTag(code)
    if (tag != null && code[tag.last - 1] == '/') {
        val opened = code.substring(tag).removeSuffix("/>").trimEnd() + ">\n  $element\n</svg>"
        return code.replaceRange(tag, opened)
    }
    return if (code.isBlank()) element else code.trimEnd() + "\n$element"
}

private val tokens = Regex(
    listOf(
        """<!--[\s\S]*?-->""",
        """<\?[\s\S]*?\?>""",
        """<!\[CDATA\[[\s\S]*?\]\]>""",
        """<!DOCTYPE[^>\[]*(?:\[[\s\S]*?\])?\s*>""",
        // Spaces matter inside these, so they are kept exactly as written.
        """<(text|style|script|title|desc)(?=[\s>])$ATTRIBUTES(?<!/)>[\s\S]*?</\1\s*>""",
        """</?[^\s>!?]$ATTRIBUTES>""",
        """[^<]+""",
        "<",
    ).joinToString("|"),
)

/** One tag per line, indented by nesting. */
fun formatSvg(code: String): String {
    val lines = StringBuilder()
    var depth = 0
    for (token in tokens.findAll(code)) {
        val text = token.value.trim()
        if (text.isEmpty()) continue
        val isWhole = token.groupValues[1].isNotEmpty()
        val isTag = !isWhole && text.length > 1 && text[0] == '<' && text[1] !in "!?"
        if (isTag && text.startsWith("</")) depth = maxOf(0, depth - 1)
        lines.append("  ".repeat(depth))
        lines.append(if (isTag) text.replace(Regex("""\s*\n\s*"""), " ") else text).append('\n')
        if (isTag && !text.startsWith("</") && !text.endsWith("/>")) depth++
    }
    return lines.toString().trimEnd()
}

/** @property brokenLine first line that isn't valid, or null when the whole file can be read */
class SvgCheck(val elements: Int, val brokenLine: Int?)

fun checkSvg(code: String): SvgCheck {
    var elements = 0
    val reader = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            elements++
        }

        // Keeps the parser from fetching the document type from the web.
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
    }
    val brokenLine = try {
        SAXParserFactory.newInstance().newSAXParser().parse(InputSource(StringReader(code)), reader)
        null
    } catch (e: SAXParseException) {
        maxOf(1, e.lineNumber)
    } catch (_: SAXException) {
        1
    }
    return SvgCheck(elements, brokenLine)
}

/** Size in the words of the file, such as "200 × 150" or "10mm × 5mm"; null when it doesn't say. */
fun svgSizeText(code: String): String? {
    val width = svgAttribute(code, "width")
    val height = svgAttribute(code, "height")
    if (!width.isNullOrBlank() && !height.isNullOrBlank()) return "$width × $height"
    val box = svgAttribute(code, "viewBox")?.trim()?.split(Regex("""[\s,]+""")) ?: return null
    return if (box.size == 4) "${box[2]} × ${box[3]}" else null
}
