package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal enum class MarkdownPane(val label: String) { EDITOR("Editor"), SPLIT("Split"), PREVIEW("Preview") }

/** The formatted text in a card that scrolls on its own. */
@Composable
internal fun MarkdownCard(markdown: String, modifier: Modifier = Modifier) {
    val blocks by produceState<List<MarkdownBlock>?>(null, markdown) {
        // Waits for a pause in the typing, but not when the page opens.
        if (value != null) delay(150)
        value = withContext(Dispatchers.Default) { parseMarkdown(markdown) }
    }
    AppCard(modifier) {
        val shown = blocks ?: return@AppCard
        if (shown.isEmpty()) {
            HintText("The formatted text appears here.", Modifier.padding(16.dp))
            return@AppCard
        }
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shown) { Block(it, MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

@Composable
private fun Block(block: MarkdownBlock, color: Color) {
    when (block) {
        is MarkdownBlock.Heading -> Spans(
            block.content,
            when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            },
            color,
            Modifier.semantics { heading() },
        )
        is MarkdownBlock.Paragraph -> Paragraph(block.content, color)
        is MarkdownBlock.CodeBlock -> Text(
            block.text,
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant)
                .horizontalScroll(rememberScrollState()).padding(12.dp),
            style = MonoText.Body,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = false,
        )
        is MarkdownBlock.Quote -> {
            val bar = MaterialTheme.colorScheme.outlineVariant
            Column(
                Modifier.drawBehind { drawRect(bar, size = Size(3.dp.toPx(), size.height)) }.padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { block.blocks.forEach { Block(it, MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        is MarkdownBlock.Listing -> Listing(block, color)
        is MarkdownBlock.Table -> Table(block, color)
        MarkdownBlock.Rule -> RowDivider()
    }
}

@Composable
private fun Listing(list: MarkdownBlock.Listing, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.items.forEachIndexed { index, item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.done == null) {
                    Text(
                        if (list.first == null) "•" else "${list.first + index}.",
                        Modifier.widthIn(min = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                    )
                } else {
                    Icon(
                        if (item.done) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        if (item.done) "Done" else "Not done",
                        Modifier.size(20.dp),
                        tint = if (item.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { item.blocks.forEach { Block(it, color) } }
            }
        }
    }
}

/** Cells stay on one line, so the rows of all columns line up; a wide table scrolls sideways. */
@Composable
private fun Table(table: MarkdownBlock.Table, color: Color) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        table.columns.forEachIndexed { column, align ->
            Column(Modifier.width(IntrinsicSize.Max)) {
                Cell(table.header[column], MaterialTheme.typography.titleSmall, color, align)
                table.rows.forEach { row ->
                    RowDivider()
                    Cell(row[column], MaterialTheme.typography.bodyMedium, color, align)
                }
            }
        }
    }
}

@Composable
private fun Cell(content: List<MarkdownSpan>, style: TextStyle, color: Color, align: TableAlign) {
    Spans(
        content,
        style,
        color,
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        softWrap = false,
        textAlign = when (align) {
            TableAlign.START -> TextAlign.Start
            TableAlign.CENTER -> TextAlign.Center
            TableAlign.END -> TextAlign.End
        },
    )
}

/** Pictures on their own are shown. Inside a sentence their description has to do. */
@Composable
private fun Paragraph(content: List<MarkdownSpan>, color: Color) {
    val pictures = content.filterIsInstance<MarkdownSpan.Picture>()
    val onlyPictures = pictures.isNotEmpty() && content.all {
        it is MarkdownSpan.Picture || it == MarkdownSpan.Break || (it is MarkdownSpan.Plain && it.text.isBlank())
    }
    if (onlyPictures) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { pictures.forEach { Picture(it) } }
    } else {
        Spans(content, MaterialTheme.typography.bodyMedium, color)
    }
}

@Composable
private fun Picture(picture: MarkdownSpan.Picture) {
    var failed by remember(picture.url) { mutableStateOf(!canOpen(picture.url)) }
    if (failed) {
        HintText("Picture not available: ${picture.description.ifBlank { picture.url }}")
    } else {
        AsyncImage(
            model = picture.url,
            contentDescription = picture.description.ifBlank { null },
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).clip(MaterialTheme.shapes.small),
            onError = { failed = true },
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun Spans(
    content: List<MarkdownSpan>,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    textAlign: TextAlign? = null,
) {
    val link = MaterialTheme.colorScheme.primary
    val code = MaterialTheme.colorScheme.surfaceVariant
    val text = remember(content, link, code) { buildAnnotatedString { appendSpans(content, link, code) } }
    Text(text, modifier, color = color, style = style, softWrap = softWrap, textAlign = textAlign)
}

private fun AnnotatedString.Builder.appendSpans(spans: List<MarkdownSpan>, link: Color, code: Color) {
    val linkStyles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
    for (span in spans) {
        when (span) {
            is MarkdownSpan.Plain -> append(span.text)
            is MarkdownSpan.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(span.text) }
            is MarkdownSpan.Styled -> {
                val style = when (span.mark) {
                    TextMark.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    TextMark.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    TextMark.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                }
                withStyle(style) { appendSpans(span.content, link, code) }
            }
            is MarkdownSpan.Link ->
                if (canOpen(span.url)) withLink(LinkAnnotation.Url(span.url, linkStyles)) { appendSpans(span.content, link, code) }
                else appendSpans(span.content, link, code)
            is MarkdownSpan.Picture -> append(span.description.ifBlank { span.url })
            MarkdownSpan.Break -> append('\n')
        }
    }
}
