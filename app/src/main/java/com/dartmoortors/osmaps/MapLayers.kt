package com.dartmoortors.osmaps

/** Which map type to draw, given what was chosen and whether OS Maps can be used. */
object MapLayers {
    /** Saved as a map type, after 0=Normal, 1=Satellite, 2=Terrain and 3=Hybrid. */
    const val OS_MAPS = 4

    fun visible(chosen: Int, previous: Int, osMapsUnlocked: Boolean): Int =
        if (chosen == OS_MAPS && !osMapsUnlocked) previous else chosen
}
