package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import cv.toolkit.R
import cv.toolkit.data.OpenData
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import kotlinx.coroutines.CancellationException
import java.util.Currency
import java.util.Locale
import kotlin.math.abs


private class RatesAnswer(
    @SerializedName("result") val result: String?,
    @SerializedName("time_last_update_unix") val updated: Long?,
    @SerializedName("rates") val rates: Map<String, Double?>?,
)

/** How much of each currency one US dollar buys. */
private class RateTable(val perDollar: Map<String, Double>, val updated: Long?)

private data class CurrencyChoice(val code: String, val name: String)

private val mainCurrencies = listOf(
    CurrencyChoice("USD", "US Dollar"),
    CurrencyChoice("EUR", "Euro"),
    CurrencyChoice("GBP", "British Pound"),
    CurrencyChoice("JPY", "Japanese Yen"),
    CurrencyChoice("CNY", "Chinese Yuan"),
    CurrencyChoice("KRW", "South Korean Won"),
    CurrencyChoice("AUD", "Australian Dollar"),
    CurrencyChoice("CAD", "Canadian Dollar"),
    CurrencyChoice("CHF", "Swiss Franc"),
    CurrencyChoice("HKD", "Hong Kong Dollar"),
    CurrencyChoice("SGD", "Singapore Dollar"),
    CurrencyChoice("MYR", "Malaysian Ringgit"),
    CurrencyChoice("THB", "Thai Baht"),
    CurrencyChoice("INR", "Indian Rupee"),
    CurrencyChoice("IDR", "Indonesian Rupiah"),
    CurrencyChoice("PHP", "Philippine Peso"),
    CurrencyChoice("VND", "Vietnamese Dong"),
    CurrencyChoice("TWD", "Taiwan Dollar"),
    CurrencyChoice("BRL", "Brazilian Real"),
    CurrencyChoice("MXN", "Mexican Peso"),
    CurrencyChoice("RUB", "Russian Ruble"),
    CurrencyChoice("TRY", "Turkish Lira"),
    CurrencyChoice("ZAR", "South African Rand"),
    CurrencyChoice("SEK", "Swedish Krona"),
    CurrencyChoice("NOK", "Norwegian Krone"),
    CurrencyChoice("DKK", "Danish Krone"),
    CurrencyChoice("NZD", "New Zealand Dollar"),
    CurrencyChoice("SAR", "Saudi Riyal"),
    CurrencyChoice("AED", "UAE Dirham"),
    CurrencyChoice("KWD", "Kuwaiti Dinar"),
)

private const val RATES_URL = "https://open.er-api.com/v6/latest/USD"

@Composable
fun CurrencyConverterScreen(navController: NavController) {
    var input by rememberSaveable { mutableStateOf("1") }
    var from by rememberSaveable { mutableStateOf("USD") }
    var to by rememberSaveable { mutableStateOf("EUR") }
    var table by remember { mutableStateOf<RateTable?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loads by remember { mutableIntStateOf(0) }

    LaunchedEffect(loads) {
        error = null
        try {
            table = loadRates(refresh = loads > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = OpenData.describe(e)
        }
    }

    val rates = table
    val currencies = remember(rates) { currenciesIn(rates) }
    val amount = parseDecimal(input)?.takeIf { it >= 0 }
    val invalid = input.isNotBlank() && amount == null

    val rate = rates?.let { crossRate(it.perDollar, from, to) }
    val updated = rates?.updated?.let { it * 1000 }
    val asked = amount?.let { "${formatDecimal(it)} $from" }.orEmpty()
    val answer = if (amount == null || rate == null) null else "${moneyText(amount * rate)} $to"
    val pair = if (rate == null) emptyList() else listOf("1 $from" to "${rateFigure(rate)} $to", "1 $to" to "${rateFigure(1 / rate)} $from")

    ToolPage(
        stringResource(R.string.currency_converter_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(rate != null) { resultReport("Currency conversion", listOf(asked to answer) + pair + ("Rates from" to updated?.let(::dayTimeText))) }
            IconButton(onClick = { loads++ }) { Icon(Icons.Filled.Refresh, "Refresh rates") }
        },
    ) {
        SectionCard {
            AppTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Amount") },
                placeholder = { Text("100") },
                suffix = { Text(from) },
                trailingIcon = if (input.isEmpty()) null else {
                    { ClearButton { input = "" } }
                },
                supportingText = if (invalid) {
                    { Text("Enter an amount, like 12.50") }
                } else null,
                isError = invalid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            )
            SwapFields(
                onSwap = { from = to.also { to = from } },
                from = { CurrencyField("From", currencies, from) { from = it } },
                to = { CurrencyField("To", currencies, to) { to = it } },
            )
        }
        when {
            rates == null && error != null -> ErrorState(error.orEmpty(), { loads++ })
            rates == null -> LoadingState(message = "Loading today's rates")
            rate == null -> ErrorState("There is no rate for this pair today.", { loads++ })
            else -> {
                if (amount != null && answer != null) {
                    ResultFigure(
                        "$asked is",
                        answer,
                        note = updated?.let { "Rates from ${dayTimeText(it)}" },
                        copy = moneyText(amount * rate).replace(",", ""),
                    )
                }
                InfoRowsCard("Rate", pair)
                InfoRowsCard(
                    "Common amounts",
                    listOf(5, 10, 50, 100, 500, 1000).map {
                        String.format(Locale.US, "%,d %s", it, from) to "${moneyText(it * rate)} $to"
                    },
                )
                HintText("Mid-market rates from ExchangeRate-API, updated once a day. Banks and cards add their own fee.")
            }
        }
    }
}

@Composable
private fun CurrencyField(label: String, currencies: List<CurrencyChoice>, code: String, onSelect: (String) -> Unit) {
    SelectField(
        label = label,
        options = currencies,
        selected = currencies.firstOrNull { it.code == code },
        onSelect = { onSelect(it.code) },
        modifier = Modifier.fillMaxWidth(),
        optionSupporting = { it.code },
        optionLabel = { it.name },
    )
}

private suspend fun loadRates(refresh: Boolean): RateTable {
    val answer = OpenData.json<RatesAnswer>(RATES_URL, RatesAnswer::class.java, refresh = refresh, maxAgeMinutes = 60)
    val rates = answer.rates.orEmpty().mapNotNull { (code, rate) -> if (rate != null && rate > 0) code to rate else null }.toMap()
    if (answer.result != "success" || rates.isEmpty()) throw JsonParseException("No rates")
    return RateTable(rates, answer.updated)
}

/** The usual currencies first, then everything else there is a rate for. */
private fun currenciesIn(table: RateTable?): List<CurrencyChoice> {
    if (table == null) return mainCurrencies
    val known = mainCurrencies.map { it.code }.toSet()
    val others = table.perDollar.keys.filter { it !in known }.mapNotNull { code ->
        val name = try {
            Currency.getInstance(code).getDisplayName(Locale.ENGLISH)
        } catch (_: IllegalArgumentException) {
            return@mapNotNull null
        }
        CurrencyChoice(code, name)
    }
    return mainCurrencies + others.sortedBy { it.name }
}

/** One table is enough for every pair: from → dollar → to. */
internal fun crossRate(perDollar: Map<String, Double>, from: String, to: String): Double? {
    if (from == to) return 1.0
    val source = perDollar[from] ?: return null
    val target = perDollar[to] ?: return null
    return target / source
}

/** Two decimals, or four digits when the amount is below one. */
internal fun moneyText(value: Double): String =
    if (abs(value) >= 1 || value == 0.0) String.format(Locale.US, "%,.2f", value) else formatDecimal(value, 4)

private fun rateFigure(rate: Double): String = formatDecimal(rate, 6)
