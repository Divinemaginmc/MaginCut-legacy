package com.example.engine

/**
 * Absolution release naming: `v-MAJOR:MINOR · DATE`, e.g. **Absolution v-2:0 · 29 Nov 2026**.
 *
 * - A big update that transforms the app → [bumpMajor] (minor resets to 0).
 * - A normal feature / improvement      → [bumpMinor].
 * - The date is stamped on every build.
 *
 * The app's own numbers come from `/version.properties` via BuildConfig (see [AbsoluteMagin.version]).
 * Every engine carries its own MaginVersion too, so the Engines panel can show what changed where.
 * Pure Kotlin (no java.time: minSdk 24 has no desugaring here), so it unit-tests on the JVM.
 */
data class MaginVersion(
    val major: Int,
    val minor: Int,
    val year: Int = 0,
    val month: Int = 0,
    val day: Int = 0,
) : Comparable<MaginVersion> {

    init {
        require(major >= 0 && minor >= 0) { "version parts must be >= 0" }
    }

    /** `v-2:0` */
    val tag: String get() = "v-$major:$minor"

    val hasDate: Boolean get() = year > 0 && month in 1..12 && day in 1..31

    /** `29 Nov 2026`, or "" when undated. */
    val dateLabel: String get() = if (hasDate) "$day ${MONTHS[month - 1]} $year" else ""

    /** `v-2:0 · 29 Nov 2026` */
    val label: String get() = if (hasDate) "$tag · $dateLabel" else tag

    /** `Absolution v-2:0 · 29 Nov 2026` */
    fun full(product: String = "Absolution"): String = "$product $label"

    fun bumpMajor(): MaginVersion = copy(major = major + 1, minor = 0)
    fun bumpMinor(): MaginVersion = copy(minor = minor + 1)
    fun dated(y: Int, m: Int, d: Int): MaginVersion = copy(year = y, month = m, day = d)

    /** Dates don't take part in ordering: v-2:1 is newer than v-2:0 whatever day each was built. */
    override fun compareTo(other: MaginVersion): Int =
        compareValuesBy(this, other, MaginVersion::major, MaginVersion::minor)

    override fun toString(): String = label

    companion object {
        private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        private val TAG = Regex("""^\s*v?-?\s*(\d+)\s*[:.]\s*(\d+)""", RegexOption.IGNORE_CASE)
        private val ISO = Regex("""(\d{4})-(\d{2})-(\d{2})""")

        /** Accepts `v-2:1`, `v2:1`, `2:1`, `2.1`, optionally followed by an ISO date `2026-11-29`. */
        fun parse(s: String): MaginVersion? {
            val m = TAG.find(s) ?: return null
            val v = MaginVersion(m.groupValues[1].toInt(), m.groupValues[2].toInt())
            val d = ISO.find(s.substring(m.range.last + 1)) ?: return v
            return v.withIsoDate(d.value)
        }

        /** major/minor + `yyyy-MM-dd` (BuildConfig.ABS_BUILD_DATE). A bad date is dropped, not fatal. */
        fun of(major: Int, minor: Int, isoDate: String?): MaginVersion =
            MaginVersion(major.coerceAtLeast(0), minor.coerceAtLeast(0)).withIsoDate(isoDate)

        private fun MaginVersion.withIsoDate(iso: String?): MaginVersion {
            val m = iso?.let { ISO.matchEntire(it.trim()) } ?: return this
            val (y, mo, d) = m.destructured
            val yy = y.toInt(); val mm = mo.toInt(); val dd = d.toInt()
            return if (mm in 1..12 && dd in 1..31) dated(yy, mm, dd) else this
        }
    }
}
