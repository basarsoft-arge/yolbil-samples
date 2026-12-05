package com.basarsoft.connectedyolbil.model

// Uygulama genelinde kullanilan temel domain ve UI model tanimlarini icerir.

import androidx.annotation.StringRes
import com.basarsoft.connectedyolbil.R
import com.basarsoft.yolbil.traffic.TrafficEvent
import com.basarsoft.yolbil.traffic.TrafficEventType

/**
 * Durum bildirimi tipleri; her biri SDK trafik olayı tipine (rehberdeki 1-16 ID) karşılık gelir.
 * İkonu olan tipler bildirim ekranında kart, olmayanlar altta yazı olarak listelenir.
 */
enum class IncidentType(
    @StringRes val titleRes: Int,
    val sdkType: TrafficEventType
) {
    ACCIDENT(R.string.incident_accident, TrafficEventType.TRAFFIC_EVENT_TYPE_ACCIDENT),
    ROAD_WORK(R.string.incident_road_work, TrafficEventType.TRAFFIC_EVENT_TYPE_ROADWORK),
    POLICE(R.string.incident_police, TrafficEventType.TRAFFIC_EVENT_TYPE_POLICE),
    LANE_CLOSED(R.string.incident_lane_closed, TrafficEventType.TRAFFIC_EVENT_TYPE_LANE_CLOSURE),
    OBJECT_ON_ROAD(R.string.incident_object_on_road, TrafficEventType.TRAFFIC_EVENT_TYPE_DEBRIS),
    ROAD_CLOSURE(R.string.traffic_event_road_closure, TrafficEventType.TRAFFIC_EVENT_TYPE_ROAD_CLOSURE),
    BREAKDOWN(R.string.traffic_event_breakdown, TrafficEventType.TRAFFIC_EVENT_TYPE_BREAKDOWN),
    FALLEN_TREE(R.string.traffic_event_fallen_tree, TrafficEventType.TRAFFIC_EVENT_TYPE_FALLEN_TREE),
    FIRE(R.string.traffic_event_fire, TrafficEventType.TRAFFIC_EVENT_TYPE_FIRE),
    FLOOD(R.string.traffic_event_flood, TrafficEventType.TRAFFIC_EVENT_TYPE_FLOOD),
    SNOW_ICE(R.string.traffic_event_snow_ice, TrafficEventType.TRAFFIC_EVENT_TYPE_SNOW_ICE),
    WEATHER_HAZARD(R.string.traffic_event_weather_hazard, TrafficEventType.TRAFFIC_EVENT_TYPE_WEATHER_HAZARD),
    ANIMAL(R.string.traffic_event_animal, TrafficEventType.TRAFFIC_EVENT_TYPE_ANIMAL),
    POTHOLE(R.string.traffic_event_pothole, TrafficEventType.TRAFFIC_EVENT_TYPE_POTHOLE),
    SIGNAL_FAULT(R.string.traffic_event_signal_fault, TrafficEventType.TRAFFIC_EVENT_TYPE_SIGNAL_FAULT),
    EVENT(R.string.traffic_event_event, TrafficEventType.TRAFFIC_EVENT_TYPE_EVENT);

    companion object {
        /** Okuma yanıtlarındaki tip adı (ör. "accident") için karşılık; tabloda yoksa null. */
        fun fromTypeName(typeName: String): IncidentType? =
            values().firstOrNull { TrafficEvent.getTypeName(it.sdkType) == typeName }

        fun fromSdkType(type: TrafficEventType): IncidentType? = values().firstOrNull { it.sdkType == type }
    }
}
