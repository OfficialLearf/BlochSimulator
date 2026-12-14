package org.quantum.blochsim

import org.quantum.blochsim.Complex.Companion.ONE
import org.quantum.blochsim.Complex.Companion.ZERO
import kotlin.math.*

data class Gate (val a: Complex,val b: Complex, val c: Complex, val d: Complex) {

    fun dagger() = Gate(a.conjugate(), c.conjugate(), b.conjugate(), d.conjugate())

    fun approxEquals(o: Gate, eps: Double = 1e-9) =
        listOf(a - o.a, b - o.b, c - o.c, d - o.d).all { it.abs() < eps }

    fun isUnitary() = (dagger() * this).approxEquals(I)

    //Matrix*Vector
    fun apply(state: Qubit) = Qubit(
        a * state.alpha + b * state.beta, c*state.alpha + d*state.beta
    )

    operator fun times(o: Gate) = Gate(
        a * o.a + b * o.c, a * o.b + b * o.d,
        c * o.a + d * o.c, c * o.b + d * o.d
    )
    companion object {
        private val S2 = 1.0 / sqrt(2.0)

        //IDENTITY GATE
        //[1,0]
        //[0,1]
        val I = Gate(ONE, ZERO, ZERO, ONE)

        //X-GATE
        //[0,1]
        //[1,0]
        val X = Gate(ZERO, ONE, ONE, ZERO)

        //Y-GATE
        //[0,-i]
        //[i,0]
        val Y = Gate(ZERO, Complex(0.0, -1.0), Complex(0.0, 1.0), ZERO)

        //Z-GATE
        //[1,0]
        //[0,-1]
        val Z = Gate(ONE, ZERO, ZERO, Complex(-1.0, 0.0))

        //HADAMARD GATE
        // 1/SQRT(2)*[1,1]
        //           [1,-1]
        val H = Gate(Complex(S2, 0.0), Complex(S2, 0.0),
            Complex(S2, 0.0), Complex(-S2, 0.0))

        //PHASE-GATE (S)
        //[1,0]
        //[0,i]
        val S = Gate(ONE, ZERO, ZERO, Complex(0.0, 1.0))

        //S-DAGGER GATE (inverse of S)
        //[1,0]
        //[0,-i]
        val Sdg = S.dagger()

        //T-GATE (pi/8 gate)
        //[1,0]
        //[0,e^(i*pi/4)]
        val T = phase(PI / 4)

        //T-DAGGER GATE (inverse of T)
        //[1,0]
        //[0,e^(-i*pi/4)]
        val Tdg = T.dagger()

        //GENERAL PHASE GATE
        //[1,0]
        //[0,e^(i*t)]
        fun phase(t: Double) = Gate(ONE, ZERO, ZERO, Complex.polar(1.0, t))

        //RX ROTATION (around the X axis by angle t)
        //[cos(t/2),    -i*sin(t/2)]
        //[-i*sin(t/2), cos(t/2)   ]
        fun rx(t: Double): Gate {
            val c = Complex(cos(t / 2), 0.0)
            val s = Complex(0.0, -sin(t / 2))
            return Gate(c, s, s, c)
        }

        //RY ROTATION (around the Y axis by angle t)
        //[cos(t/2), -sin(t/2)]
        //[sin(t/2), cos(t/2) ]
        fun ry(t: Double): Gate {
            val c = Complex(cos(t / 2), 0.0)
            val s = Complex(sin(t / 2), 0.0)
            return Gate(c, -s, s, c)
        }

        //RZ ROTATION (around the Z axis by angle t)
        //[e^(-i*t/2), 0         ]
        //[0,          e^(i*t/2) ]
        fun rz(t: Double) =
            Gate(Complex.polar(1.0, -t / 2), ZERO, ZERO, Complex.polar(1.0, t / 2))
    }
}