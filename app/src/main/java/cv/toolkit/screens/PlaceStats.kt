package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cv.toolkit.data.placeName
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField

/** Where and when, side by side. Both keep their place while the data that fills them loads. */
@Composable
internal fun PlaceYearFilters(
    places: List<String>,
    place: String,
    onPlace: (String) -> Unit,
    years: List<Int>,
    year: Int?,
    onYear: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlaceField(places, place, onPlace, Modifier.weight(1.6f))
        SelectField("Year", years, year, onYear, Modifier.weight(1f), placeholder = "–")
    }
}

@Composable
internal fun PlaceField(places: List<String>, place: String, onPlace: (String) -> Unit, modifier: Modifier = Modifier) {
    SelectField("Area", places, place, onPlace, modifier, optionLabel = { placeName(it) })
}

/** The states from highest to lowest. Leave the national total out of [values]. */
@Composable
internal fun StateRankingCard(title: String, values: Map<String, Double>, unit: String? = null, valueFormat: (Double) -> String) {
    RankingCard(title, values.mapKeys { placeName(it.key) }, unit, valueFormat = valueFormat)
}

/** Named figures from highest to lowest, all in one [unit]. */
@Composable
internal fun RankingCard(
    title: String,
    values: Map<String, Double>,
    unit: String? = null,
    limit: Int = Int.MAX_VALUE,
    valueFormat: (Double) -> String,
) {
    if (values.isEmpty()) return
    val bars = values.entries.sortedByDescending { it.value }.take(limit).map { ChartPoint(it.key, it.value.toFloat()) }
    SectionCard(title = title) {
        if (unit != null) {
            Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RankedBars(bars, valueFormat = valueFormat)
    }
}
