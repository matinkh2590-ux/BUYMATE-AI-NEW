package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object PersianFormatters {
    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(persianDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatToman(amount: Long?): String {
        if (amount == null) return "نامشخص"
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = '٬'
        }
        val formatted = DecimalFormat("#,###", symbols).format(amount)
        return "${toPersianDigits(formatted)} تومان"
    }

    fun formatNumber(value: Int?): String {
        if (value == null) return "نامشخص"
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = '٬'
        }
        val formatted = DecimalFormat("#,###", symbols).format(value)
        return toPersianDigits(formatted)
    }

    fun formatRating(rating: Double?): String {
        if (rating == null) return "تایید نشده"
        return "${toPersianDigits(String.format(Locale.US, "%.1f", rating))} از ۵"
    }
}
