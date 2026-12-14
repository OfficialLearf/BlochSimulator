package org.quantum.blochsim

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GateTest {

    private val eps = 1e-9

    private val allGates = listOf(
        "I" to Gate.I, "X" to Gate.X, "Y" to Gate.Y, "Z" to Gate.Z,
        "H" to Gate.H, "S" to Gate.S, "Sdg" to Gate.Sdg,
        "T" to Gate.T, "Tdg" to Gate.Tdg,
        "phase" to Gate.phase(0.7),
        "rx" to Gate.rx(1.3), "ry" to Gate.ry(2.1), "rz" to Gate.rz(0.4)
    )

    // ---------- helpers ----------

    private fun assertGateEquals(expected: Gate, actual: Gate, msg: String = "") =
        assertTrue(expected.approxEquals(actual, eps), "Gates differ $msg: $expected vs $actual")

    private fun assertQubitEquals(expected: Qubit, actual: Qubit) {
        assertEquals(expected.alpha.real, actual.alpha.real, eps)
        assertEquals(expected.alpha.imag, actual.alpha.imag, eps)
        assertEquals(expected.beta.real, actual.beta.real, eps)
        assertEquals(expected.beta.imag, actual.beta.imag, eps)
    }

    private fun assertBloch(x: Double, y: Double, z: Double, q: Qubit) {
        val (bx, by, bz) = q.bloch()
        assertEquals(x, bx, eps, "Bloch x")
        assertEquals(y, by, eps, "Bloch y")
        assertEquals(z, bz, eps, "Bloch z")
    }

    // ---------- unitarity ----------

    @Test
    fun allGatesAreUnitary() {
        allGates.forEach { (name, g) -> assertTrue(g.isUnitary(), "$name is not unitary") }
    }

    @Test
    fun gatesPreserveNormalization() {
        val start = Qubit.fromAngles(1.1, 2.3)
        allGates.forEach { (name, g) ->
            val out = g.apply(start)
            val norm = out.alpha.absSquared() + out.beta.absSquared()
            assertEquals(1.0, norm, eps, "$name changed the norm")
        }
    }

    // ---------- gate identities ----------

    @Test
    fun selfInverseGates() {
        listOf(Gate.X, Gate.Y, Gate.Z, Gate.H).forEach {
            assertGateEquals(Gate.I, it * it)
        }
    }

    @Test
    fun phaseGateRelations() {
        assertGateEquals(Gate.Z, Gate.S * Gate.S)
        assertGateEquals(Gate.S, Gate.T * Gate.T)
        assertGateEquals(Gate.I, Gate.S * Gate.Sdg)
        assertGateEquals(Gate.I, Gate.T * Gate.Tdg)
    }

    @Test
    fun hadamardConjugation() {
        assertGateEquals(Gate.Z, Gate.H * Gate.X * Gate.H)
        assertGateEquals(Gate.X, Gate.H * Gate.Z * Gate.H)
    }

    @Test
    fun rotationsByZeroAreIdentity() {
        assertGateEquals(Gate.I, Gate.rx(0.0))
        assertGateEquals(Gate.I, Gate.ry(0.0))
        assertGateEquals(Gate.I, Gate.rz(0.0))
        assertGateEquals(Gate.I, Gate.phase(0.0))
    }

    @Test
    fun rotationsCompose() {
        assertGateEquals(Gate.rx(1.0 + 0.5), Gate.rx(1.0) * Gate.rx(0.5))
        assertGateEquals(Gate.ry(1.0 + 0.5), Gate.ry(1.0) * Gate.ry(0.5))
        assertGateEquals(Gate.rz(1.0 + 0.5), Gate.rz(1.0) * Gate.rz(0.5))
    }

    @Test
    fun rxPiIsXUpToGlobalPhase() {
        // Rx(pi) = -i * X, which is the same physical gate as X
        val mi = Complex(0.0, -1.0)
        val expected = Gate(Complex.ZERO, mi, mi, Complex.ZERO)
        assertGateEquals(expected, Gate.rx(PI))
    }

    @Test
    fun daggerIsInverse() {
        allGates.forEach { (name, g) ->
            assertGateEquals(Gate.I, g.dagger() * g, name)
        }
    }

    // ---------- applying to states ----------

    @Test
    fun basicGateActions() {
        assertQubitEquals(Qubit.One, Gate.X.apply(Qubit.Zero))
        assertQubitEquals(Qubit.Plus, Gate.H.apply(Qubit.Zero))
        assertQubitEquals(Qubit.Minus, Gate.Z.apply(Qubit.Plus))
        assertQubitEquals(Qubit.PlusI, Gate.S.apply(Qubit.Plus))
        assertQubitEquals(Qubit.Zero, Gate.H.apply(Qubit.Plus))
    }

    @Test
    fun rotationsMoveBlochVectorCorrectly() {
        assertBloch(1.0, 0.0, 0.0, Gate.ry(PI / 2).apply(Qubit.Zero))
        assertBloch(0.0, -1.0, 0.0, Gate.rx(PI / 2).apply(Qubit.Zero))
        assertBloch(0.0, 1.0, 0.0, Gate.rz(PI / 2).apply(Qubit.Plus))
        assertBloch(0.0, 0.0, -1.0, Gate.rx(PI).apply(Qubit.Zero))
    }

    @Test
    fun compositionOrder() {
        // (Z * H) means: apply H first, then Z
        assertQubitEquals(Qubit.Minus, (Gate.Z * Gate.H).apply(Qubit.Zero))
        // (H * Z) means: apply Z first, then H. Z|0> = |0>, so the result is |+>
        assertQubitEquals(Qubit.Plus, (Gate.H * Gate.Z).apply(Qubit.Zero))
    }

    @Test
    fun composedGateEqualsStepByStep() {
        val start = Qubit.fromAngles(0.8, 1.9)
        val stepwise = Gate.T.apply(Gate.H.apply(Gate.S.apply(start)))
        val composed = (Gate.T * Gate.H * Gate.S).apply(start)
        assertQubitEquals(stepwise, composed)
    }

    // ---------- Qubit ----------

    @Test
    fun blochVectorsOfBasisStates() {
        assertBloch(0.0, 0.0, 1.0, Qubit.Zero)
        assertBloch(0.0, 0.0, -1.0, Qubit.One)
        assertBloch(1.0, 0.0, 0.0, Qubit.Plus)
        assertBloch(-1.0, 0.0, 0.0, Qubit.Minus)
        assertBloch(0.0, 1.0, 0.0, Qubit.PlusI)
        assertBloch(0.0, -1.0, 0.0, Qubit.MinusI)
    }

    @Test
    fun fromAnglesMatchesBlochVector() {
        val theta = 1.0
        val phi = 2.0
        val (x, y, z) = Qubit.fromAngles(theta, phi).bloch()
        assertEquals(sin(theta) * cos(phi), x, eps)
        assertEquals(sin(theta) * sin(phi), y, eps)
        assertEquals(cos(theta), z, eps)
    }

    @Test
    fun fromAmplitudesNormalizes() {
        val q = Qubit.fromAmplitudes(Complex(1.0, 1.0), Complex(1.0, -1.0))
        assertEquals(1.0, q.alpha.absSquared() + q.beta.absSquared(), eps)
    }

    @Test
    fun invalidQubitsAreRejected() {
        assertFailsWith<IllegalArgumentException> { Qubit(Complex(1.0, 0.0), Complex(1.0, 0.0)) }
        assertFailsWith<IllegalArgumentException> { Qubit.fromAmplitudes(Complex.ZERO, Complex.ZERO) }
    }

    // ---------- Complex ----------

    @Test
    fun complexArithmetic() {
        val a = Complex(3.0, 2.0)
        val b = Complex(1.0, 4.0)
        val p = a * b                       // (3+2i)(1+4i) = -5 + 14i
        assertEquals(-5.0, p.real, eps)
        assertEquals(14.0, p.imag, eps)
        assertEquals(Complex(-1.0, 0.0).real, (Complex.I * Complex.I).real, eps)
        assertEquals(sqrt(13.0), a.abs(), eps)
    }
}