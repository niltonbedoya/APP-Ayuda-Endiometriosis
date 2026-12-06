package com.ayudaendo.app.ui.screens.home

import java.time.LocalDate

/**
 * The calendar date of ring segment [index] (0 = day 1 of the cycle): the ring starts on the cycle's first day and
 * [dayOfCycle] is today's day, so day 1 is `dayOfCycle - 1` days before [today] and later segments are the days
 * ahead. Future days of the cycle map to future dates; a note may be written for them too (S4).
 */
fun ringDayDate(today: LocalDate, dayOfCycle: Int, index: Int): LocalDate = today.minusDays((dayOfCycle - 1 - index).toLong())
