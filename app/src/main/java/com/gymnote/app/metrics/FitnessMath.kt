package com.gymnote.app.metrics

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.min

object FitnessMath {
    const val VERSION = "1"
    const val LB_IN_KG = 0.45359237
    fun kg(value: Double, unit: String) = if (unit == "lb") value * LB_IN_KG else value
    fun display(valueKg: Double, unit: String) = if (unit == "lb") valueKg / LB_IN_KG else valueKg

    fun oneRm(weight: Double, reps: Int, formula: String = "Epley"): Double? {
        if (!weight.isFinite() || weight <= 0 || reps <= 0) return null
        if (reps == 1) return weight
        return when (formula) {
            "Epley" -> weight * (1 + reps / 30.0)
            "Brzycki" -> if (reps < 37) 36 * weight / (37 - reps) else null
            else -> null
        }
    }

    fun leanMass(weight: Double, fatPercent: Double): Double? =
        if (weight.isFinite() && weight > 0 && fatPercent in 0.0..100.0) weight * (1 - fatPercent / 100) else null

    fun katch(weight: Double, fatPercent: Double) = leanMass(weight, fatPercent)?.let { 370 + 21.6 * it }
    fun mifflin(weight: Double, heightCm: Double, age: Int, sex: String): Double? {
        if (!weight.isFinite() || weight <= 0 || !heightCm.isFinite() || heightCm <= 0 || age <= 0) return null
        val offset = when (sex) { "남성" -> 5; "여성" -> -161; else -> return null }
        return (10 * weight + 6.25 * heightCm - 5 * age + offset).takeIf { it > 0 }
    }
    data class Macros(val protein: Double, val fat: Double, val carbs: Double)
    fun macros(kcal: Double, protein: Double, fat: Double): Macros? {
        if (!kcal.isFinite() || !protein.isFinite() || !fat.isFinite() || kcal <= 0 || protein < 0 || fat < 0) return null
        val carbs = (kcal - 4 * protein - 9 * fat) / 4
        return if (carbs < 0) null else Macros(protein, fat, carbs)
    }

    /** Weights are whole grams. Counts in storage include both ends of the bar. */
    data class Plates(val total: Int, val eachSide: Map<Int, Int>)
    fun plates(target: Int, bar: Int, inventory: Map<Int, Int>): Plates? {
        if (bar <= 0 || target < bar || target > 1_000_000 || inventory.size > 24 ||
            inventory.any { it.key !in 1..1_000_000 || it.value !in 0..1000 }) return null
        val usable = inventory.entries.filter { it.value >= 2 && it.key <= (target - bar) / 2 }.sortedByDescending { it.key }
        if (usable.isEmpty()) return Plates(bar, emptyMap())
        val step = usable.map { it.key }.reduce(::gcd)
        val limit = (target - bar) / 2 / step
        val unavailable = limit + 1
        var previous = IntArray(limit + 1) { unavailable }.also { it[0] = 0 }
        val chosen = ArrayList<IntArray>()
        // Per residue, a monotonic queue finds the fewest plates within the available count.
        for ((grams, totalCount) in usable) {
            val weight = grams / step
            val count = totalCount / 2
            val next = IntArray(limit + 1) { unavailable }
            val picked = IntArray(limit + 1)
            val queue = IntArray(limit / weight + 1)
            for (residue in 0 until weight) {
                var head = 0
                var tail = 0
                for (n in 0..(limit - residue) / weight) {
                    val sum = residue + n * weight
                    while (head < tail && queue[head] < n - count) head++
                    if (previous[sum] < unavailable) {
                        val cost = previous[sum] - n
                        while (head < tail && previous[residue + queue[tail - 1] * weight] - queue[tail - 1] >= cost) tail--
                        queue[tail++] = n
                    }
                    if (head < tail) {
                        picked[sum] = n - queue[head]
                        next[sum] = previous[sum - picked[sum] * weight] + picked[sum]
                    }
                }
            }
            chosen.add(picked)
            previous = next
        }
        var sum = previous.indexOfLast { it < unavailable }
        val actual = bar + sum * step * 2
        val counts = linkedMapOf<Int, Int>()
        for (i in usable.indices.reversed()) {
            val used = chosen[i][sum]
            if (used > 0) counts[usable[i].key] = used
            sum -= used * (usable[i].key / step)
        }
        return Plates(actual, counts.toSortedMap(reverseOrder()))
    }
    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    fun grams(text: String): Int? = try {
        BigDecimal(text.trim()).movePointRight(3).setScale(0, RoundingMode.UNNECESSARY).intValueExact().takeIf { it in 1..1_000_000 }
    } catch (_: NumberFormatException) { null } catch (_: ArithmeticException) { null }

    fun inventory(text: String): Map<Int, Int>? {
        if (text.isBlank()) return emptyMap()
        val counts = linkedMapOf<Int, Int>()
        for (token in text.split(",", "\n")) {
            val pair = token.trim().split(":")
            if (pair.size != 2) return null
            val weight = grams(pair[0]) ?: return null
            val count = pair[1].trim().toIntOrNull()?.takeIf { it in 0..1000 } ?: return null
            if (counts.put(weight, count) != null || counts.size > 24) return null
        }
        return counts
    }
}

internal val periods = listOf("이번 주", "이번 달", "최근 7일", "최근 30일", "최근 90일", "6개월", "1년", "전체", "직접 지정")

internal data class Dates(val start: LocalDate?, val end: LocalDate?) {
    operator fun contains(iso: String): Boolean =
        (start == null || iso >= start.toString()) && (end == null || iso <= end.toString())
    fun preceding(): Dates? {
        val last = end ?: return null
        val first = start ?: return null
        val days = ChronoUnit.DAYS.between(first, last) + 1
        return Dates(first.minusDays(days), first.minusDays(1))
    }
}

internal fun dates(name: String, today: LocalDate, weekStart: DayOfWeek, first: String, last: String): Dates {
    val start = when (name) {
        "이번 주" -> today.with(TemporalAdjusters.previousOrSame(weekStart))
        "이번 달" -> today.withDayOfMonth(1)
        "최근 7일" -> today.minusDays(6)
        "최근 30일" -> today.minusDays(29)
        "최근 90일" -> today.minusDays(89)
        "6개월" -> today.minusMonths(6).plusDays(1)
        "1년" -> today.minusYears(1).plusDays(1)
        "직접 지정" -> {
            val a = LocalDate.parse(first)
            val b = LocalDate.parse(last)
            require(!b.isBefore(a))
            return Dates(a, b)
        }
        else -> return Dates(null, null)
    }
    return Dates(start, today)
}
