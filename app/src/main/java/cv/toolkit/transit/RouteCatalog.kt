package cv.toolkit.transit

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Reader

/** A bus route. [lines] are encoded polylines, one per direction; some networks publish none. */
class BusRoute(val code: String, val title: String, val lines: List<String>)

/** Route names and lines bundled with the app; see tools/build_transit_routes.py. */
class RouteCatalog private constructor(private val networks: Map<String, Index>) {

    private class Index(val byId: Map<String, BusRoute>, val byTripPrefix: Map<String, BusRoute>)

    fun find(vehicle: TransitVehicle): BusRoute? {
        val index = networks[vehicle.network.id] ?: return null
        return index.byId[vehicle.routeCode]
            ?: index.byId[vehicle.routeCode.removeSuffix("Inbound").removeSuffix("Outbound").trim()]
            ?: index.byTripPrefix[vehicle.tripId.substringBefore('_')]
    }

    companion object {
        fun load(context: Context): RouteCatalog = context.assets.open("transit_routes.json").reader().use(::parse)

        fun parse(reader: Reader): RouteCatalog = RouteCatalog(
            JsonParser.parseReader(reader).asJsonObject.entrySet().associate { (id, network) ->
                val byId = HashMap<String, BusRoute>()
                val byTripPrefix = HashMap<String, BusRoute>()
                network.asJsonObject.getAsJsonArray("routes").forEach { element ->
                    val json = element.asJsonObject
                    val route = BusRoute(json["c"].asString, json["t"].asString, json.strings("s"))
                    byId.putIfAbsent(route.code, route)
                    json.strings("i").forEach { byId[it] = route }
                    json.strings("p").forEach { byTripPrefix[it] = route }
                }
                id to Index(byId, byTripPrefix)
            },
        )

        private fun JsonObject.strings(name: String): List<String> = getAsJsonArray(name)?.map { it.asString }.orEmpty()
    }
}
