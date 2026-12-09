package com.example.offlineobjectdetection.data.model

/** The six sides captured by the 3D Object Scanner, in capture order. */
enum class ScanSide(val key: String) {
    FRONT("front"),
    BACK("back"),
    LEFT("left"),
    RIGHT("right"),
    TOP("top"),
    BOTTOM("bottom"),
    ;

    companion object {
        fun fromKey(key: String?): ScanSide? = entries.firstOrNull { it.key == key }

        /** The first side in capture order that is not in [captured], or `null` if all six are. */
        fun nextMissing(captured: Set<ScanSide>, after: ScanSide? = null): ScanSide? {
            val order = entries
            val start = if (after == null) 0 else order.indexOf(after) + 1
            return (order.drop(start) + order.take(start)).firstOrNull { it !in captured }
        }
    }
}
