package org.quantum.blochsim

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Complex(val real: Double, val imag: Double) {
    operator fun plus(other: Complex) = Complex(real+other.real, imag+other.imag)
    operator fun minus(other: Complex) = Complex(real - other.real, imag - other.imag)
    operator fun unaryMinus() = Complex(-real, -imag)
    operator fun times(k: Double) = Complex(real * k, imag * k)
    operator fun div(k: Double) = Complex(real / k, imag / k)
    fun conjugate() = Complex(real, -imag)
    fun absSquared() = real * real + imag * imag
    fun abs() = sqrt(absSquared())
    operator fun times(other: Complex) = Complex(real*other.real - imag*other.imag,real*other.imag+imag*other.real)

    companion object {
        val ZERO = Complex(0.0, 0.0)
        val ONE = Complex(1.0, 0.0)
        val I = Complex(0.0, 1.0)

        fun polar(r: Double, theta: Double) =
            Complex(r * kotlin.math.cos(theta), r * kotlin.math.sin(theta))
    }
}