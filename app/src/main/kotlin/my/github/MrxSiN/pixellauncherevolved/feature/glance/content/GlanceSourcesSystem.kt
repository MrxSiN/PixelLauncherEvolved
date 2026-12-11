package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ChargingCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ChargingExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ConnectivityCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.StorageExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ThermalCard

/**
 * Group D: the phone's own state, read with the permissions the launcher already holds and no network
 * ("Tier A"). Every one is off until switched on, like every source.
 */
object GlanceSourcesSystem {
    val all: List<GlanceSource> = listOf(ChargingCard(), ChargingExtra(), ThermalCard(), StorageExtra(), ConnectivityCard())
}
