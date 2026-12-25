package cv.toolkit.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SvgTextTest {
    private val nested = """<!-- <svg width="1"> --><svg viewBox="0 0 20 20" stroke-width="3" width="20" height='30'>
        |<svg viewBox="0 0 5 5" width="5"/>
        |</svg>
    """.trimMargin()

    @Test
    fun `attributes come from the outermost tag`() {
        assertEquals("20", svgAttribute(nested, "width"))
        assertEquals("30", svgAttribute(nested, "height"))
        assertEquals("0 0 20 20", svgAttribute(nested, "viewBox"))
        assertNull(svgAttribute(nested, "x"))
        assertNull(svgAttribute("no drawing", "width"))
    }

    @Test
    fun `changing an attribute leaves everything else alone`() {
        assertEquals(
            nested.replace("width=\"20\"", "width=\"50\""),
            withSvgAttribute(nested, "width", "50"),
        )
        assertEquals(
            nested.replace("0 0 20 20", "0 0 9 9"),
            withSvgAttribute(nested, "viewBox", "0 0 9 9"),
        )
    }

    @Test
    fun `attributes can be added and removed`() {
        assertEquals("""<svg width="5" x="1"></svg>""", withSvgAttribute("""<svg x="1"></svg>""", "width", " 5 "))
        assertEquals("""<svg x="1"></svg>""", withSvgAttribute("""<svg width="5" x="1"></svg>""", "width", ""))
        assertEquals("""<svg x="1"></svg>""", withSvgAttribute("""<svg x="1"></svg>""", "width", ""))
        assertEquals("""<svg width="&quot;&lt;"/>""", withSvgAttribute("""<svg/>""", "width", "\"<"))
    }

    @Test
    fun `shapes go in before the closing tag`() {
        assertEquals("<svg>\n  <a/>\n  <b/>\n</svg>", withSvgElement("<svg>\n  <a/>\n</svg>", "<b/>"))
        assertEquals("<svg x=\"1\">\n  <b/>\n</svg>", withSvgElement("<svg x=\"1\" />", "<b/>"))
        assertEquals("<b/>", withSvgElement("", "<b/>"))
    }

    @Test
    fun `tidying indents by nesting and keeps text as it is`() {
        val messy = "<?xml version=\"1.0\"?><!-- a > b --><svg\n   x=\"1\"><g><text>Hi  <tspan>you</tspan></text><path d=\"M0 0\n L1 1\"/></g></svg>"
        val tidy = """
            <?xml version="1.0"?>
            <!-- a > b -->
            <svg x="1">
              <g>
                <text>Hi  <tspan>you</tspan></text>
                <path d="M0 0 L1 1"/>
              </g>
            </svg>
        """.trimIndent()
        assertEquals(tidy, formatSvg(messy))
        assertEquals(tidy, formatSvg(tidy))
    }

    @Test
    fun `the first broken line is found`() {
        val good = checkSvg("<svg>\n<g><rect/></g>\n</svg>")
        assertNull(good.brokenLine)
        assertEquals(3, good.elements)
        assertEquals(2, checkSvg("<svg>\n<rect x=1/>\n</svg>").brokenLine)
        assertEquals(1, checkSvg("nothing").brokenLine)
    }

    @Test
    fun `a document type is not fetched from the web`() {
        val code = """<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://unreachable.invalid/svg11.dtd"><svg/>"""
        assertNull(checkSvg(code).brokenLine)
    }

    @Test
    fun `the size comes from the sides or the view box`() {
        assertEquals("20 × 30", svgSizeText(nested))
        assertEquals("200 × 150", svgSizeText("""<svg viewBox="0,0 200,150"/>"""))
        assertNull(svgSizeText("<svg/>"))
    }
}
