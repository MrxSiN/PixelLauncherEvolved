package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import org.json.JSONArray
import org.json.JSONObject

/** A circle a person saved, for the `place:<id>` condition. [radius] is in metres. */
internal data class StackPlace(val id: String, val name: String, val latitude: Double, val longitude: Double, val radius: Int)

/**
 * The saved places, kept in the launcher's preferences and nowhere else: they say where a person
 * lives and works, so they are never in a backup and never logged.
 */
internal object StackPlaces {
    const val KEY = "widget_stack_places"

    /** The radius choices, in metres. */
    val RADII = intArrayOf(100, 250, 500, 1000)

    /** A place the phone is in is left only this far past its edge, so its border does not flicker. */
    const val LEAVE_MARGIN = 50

    fun parse(stored: String?): List<StackPlace> = runCatching {
        val array = JSONArray(stored ?: return emptyList())
        (0 until array.length()).mapNotNull { index ->
            val json = array.optJSONObject(index) ?: return@mapNotNull null
            val id = json.optString("id")
            val latitude = json.optDouble("lat")
            val longitude = json.optDouble("lng")
            if (id.isEmpty() || latitude.isNaN() || longitude.isNaN()) return@mapNotNull null
            StackPlace(id, json.optString("name"), latitude, longitude, json.optInt("radius", RADII[1]))
        }
    }.getOrDefault(emptyList())

    fun format(places: List<StackPlace>): String = JSONArray().apply {
        for (place in places) {
            put(
                JSONObject().put("id", place.id).put("name", place.name)
                    .put("lat", place.latitude).put("lng", place.longitude).put("radius", place.radius),
            )
        }
    }.toString()

    /** The radius to ask about [place] with, given whether the phone was in it. */
    fun askRadius(place: StackPlace, wasInside: Boolean): Int = if (wasInside) place.radius + LEAVE_MARGIN else place.radius
}
