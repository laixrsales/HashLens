package br.ufv.hashlens.ui.common

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** Textos da localização (030 contracts/exif-location.md §5). */
object LocationFormat {
    private const val METERS_PER_KM = 1000

    /**
     * Precisão horizontal: "± N m" (inteiro) até 1000 m; acima, "± N,N km" com 1 casa no separador
     * de [locale]. Sempre arredondada para cima, para nunca parecer melhor do que a informada.
     */
    fun accuracy(meters: Float, locale: Locale = Locale.getDefault()): String {
        // A partir da representação decimal do Float (8.4f → "8.4"), sem o ruído binário
        val exact = BigDecimal(meters.toString())
        return if (exact <= BigDecimal(METERS_PER_KM)) {
            "± ${exact.setScale(0, RoundingMode.CEILING).toPlainString()} m"
        } else {
            val km = exact.movePointLeft(3).setScale(1, RoundingMode.CEILING)
            val number = NumberFormat.getNumberInstance(locale).apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
                isGroupingUsed = false
            }.format(km)
            "± $number km"
        }
    }
}
