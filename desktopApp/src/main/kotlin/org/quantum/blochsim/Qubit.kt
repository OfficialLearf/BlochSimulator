package org.quantum.blochsim

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.quantum.blochsim.Complex.Companion.ONE
import org.quantum.blochsim.Complex.Companion.ZERO

data class Qubit(val alpha: Complex, val beta: Complex) {

    init {
        val norm = alpha.absSquared() + beta.absSquared()
        require(abs(norm - 1.0) < 1e-6) { "State must be normalized, got $norm" }
    }

    fun bloch(): Triple<Double, Double, Double> {
        val xy = alpha.conjugate() * beta
        return Triple(2 * xy.real, 2 * xy.imag, alpha.absSquared() - beta.absSquared())
    }

    companion object {
        private val S2 = 1.0 / sqrt(2.0)

        val Zero = Qubit(ONE, ZERO)                                    // |0>, north pole
        val One = Qubit(ZERO, ONE)                                     // |1>, south pole
        val Plus = Qubit(Complex(S2, 0.0), Complex(S2, 0.0))           // |+>
        val Minus = Qubit(Complex(S2, 0.0), Complex(-S2, 0.0))         // |->
        val PlusI = Qubit(Complex(S2, 0.0), Complex(0.0, S2))          // |+i>
        val MinusI = Qubit(Complex(S2, 0.0), Complex(0.0, -S2))        // |-i>


        fun fromAngles(theta: Double, phi: Double) =
            Qubit(Complex(cos(theta / 2), 0.0), Complex.polar(sin(theta / 2), phi))


        fun fromAmplitudes(a: Complex, b: Complex): Qubit {
            val n = sqrt(a.absSquared() + b.absSquared())
            require(n > 1e-12) { "Zero vector is not a valid state" }
            return Qubit(a / n, b / n)
        }
    }
}