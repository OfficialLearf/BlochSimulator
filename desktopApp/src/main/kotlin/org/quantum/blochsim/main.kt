package org.quantum.blochsim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.launch
import kotlin.math.*

// helpers

fun Complex.fmt(): String {
    fun clean(v: Double) = if (kotlin.math.abs(v) < 1e-9) 0.0 else v
    val re = clean(real)
    val im = clean(imag)
    return when {
        im == 0.0 -> "%.2f".format(re)
        re == 0.0 -> "%.2fi".format(im)
        else -> "%.2f%+.2fi".format(re, im)
    }
}

fun subscript(n: Int) = n.toString().map { '₀' + (it - '0') }.joinToString("")

fun Qubit.knownName(): String? {
    val (x, y, z) = bloch()
    val named = listOf(
        Triple(0.0, 0.0, 1.0) to "|0⟩", Triple(0.0, 0.0, -1.0) to "|1⟩",
        Triple(1.0, 0.0, 0.0) to "|+⟩", Triple(-1.0, 0.0, 0.0) to "|−⟩",
        Triple(0.0, 1.0, 0.0) to "|+i⟩", Triple(0.0, -1.0, 0.0) to "|−i⟩"
    )
    return named.firstOrNull { (v, _) ->
        kotlin.math.abs(x - v.first) < 1e-6 &&
                kotlin.math.abs(y - v.second) < 1e-6 &&
                kotlin.math.abs(z - v.third) < 1e-6
    }?.second
}


fun parseComplex(input: String): Complex? {
    val s = input.replace(" ", "").replace(',', '.').replace('−', '-')
    if (s.isEmpty()) return null
    var re = 0.0
    var im = 0.0
    val terms = Regex("[+-]?[^+-]+").findAll(s).map { it.value }.toList()
    if (terms.joinToString("") != s) return null
    for (t in terms) {
        if (t.endsWith("i")) {
            val coef = t.dropLast(1)
            im += when (coef) {
                "", "+" -> 1.0
                "-" -> -1.0
                else -> coef.toDoubleOrNull() ?: return null
            }
        } else {
            re += t.toDoubleOrNull() ?: return null
        }
    }
    return Complex(re, im)
}

fun Gate.partial(t: Double): Gate {
    val det = a * d - b * c
    val root = Complex.polar(1.0, atan2(det.imag, det.real) / 2)
    val inv = root.conjugate()
    val va = a * inv
    val vb = b * inv
    val vd = d * inv

    // V = cos(h) I - i sin(h) (nx X + ny Y + nz Z)
    var cosH = (va.real + vd.real) / 2
    var nx = -vb.imag
    var ny = -vb.real
    var nz = (vd.imag - va.imag) / 2
    if (cosH < 0) { cosH = -cosH; nx = -nx; ny = -ny; nz = -nz }

    val s = sqrt(nx * nx + ny * ny + nz * nz)
    if (s < 1e-9) return Gate.I
    val half = atan2(s, cosH)
    nx /= s; ny /= s; nz /= s

    val k = sin(t * half)
    val c0 = cos(t * half)
    return Gate(
        Complex(c0, -nz * k), Complex(-ny * k, -nx * k),
        Complex(ny * k, -nx * k), Complex(c0, nz * k)
    )
}

//model


data class V3(val x: Double, val y: Double, val z: Double)

private const val ARC_STEPS = 24

fun Gate.arc(from: Qubit): List<V3> = (0..ARC_STEPS).map { i ->
    val (x, y, z) = partial(i.toDouble() / ARC_STEPS).apply(from).bloch()
    V3(x, y, z)
}

data class Tracked(
    val id: Int,
    val label: String,
    val color: Color,
    val qubit: Qubit,                   // final state (after the last gate)
    val from: Qubit = qubit,            // state before the last gate
    val gate: Gate? = null,             // last gate (used for the animation)
    val initial: Qubit = qubit,         // the state it was created with (used by Reset)
    val trail: List<V3> = emptyList(),  // older path
    val arc: List<V3> = emptyList(),    // path of the last gate
    val active: Boolean = true          // gates are applied only to active (checked) states
) {

    fun shown(t: Float): Qubit =
        gate.let { g -> if (g == null || t >= 1f) qubit else g.partial(t.toDouble()).apply(from) }
}


data class Applied(val name: String, val gate: Gate, val ids: Set<Int>, val targets: String)

private val palette = listOf(
    Color(0xFFE03131), Color(0xFF1971C2), Color(0xFF2F9E44),
    Color(0xFFE8590C), Color(0xFF9C36B5), Color(0xFF0C8599)
)

class SimState {
    val states = mutableStateListOf<Tracked>()

    val history = mutableStateListOf<Applied>()

    val circuit = mutableStateListOf<Pair<String, Gate>>()

    var progress by mutableStateOf(1f)
    var busy by mutableStateOf(false)
    var durationMs by mutableStateOf(700f)

    private var counter = 0
    private var nextId = 0

    init { add(Qubit.Zero) }

    fun add(q: Qubit) {
        val label = "|ψ${subscript(++counter)}⟩"
        states.add(Tracked(nextId++, label, palette[states.size % palette.size], q))
    }

    fun clearTrails() {
        for (i in states.indices) states[i] = states[i].copy(trail = emptyList(), arc = emptyList())
    }

    private suspend fun animateGate(g: Gate, ids: Set<Int>) {
        for (i in states.indices) {
            val s = states[i]
            val older = (s.trail + s.arc).takeLast(400)
            states[i] = if (s.id in ids) {
                s.copy(qubit = g.apply(s.qubit), from = s.qubit, gate = g, trail = older, arc = g.arc(s.qubit))
            } else {
                s.copy(from = s.qubit, gate = null, trail = older, arc = emptyList())
            }
        }
        progress = 0f

        val total = durationMs.toLong().coerceAtLeast(1L)
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val raw = ((now - start) / 1_000_000f / total).coerceAtMost(1f)
            progress = raw * raw * (3f - 2f * raw)
            if (raw >= 1f) break
        }
        progress = 1f
    }

    //circuit building

    fun queue(name: String, g: Gate) { circuit.add(name to g) }

    fun unqueue() { if (circuit.isNotEmpty()) circuit.removeAt(circuit.lastIndex) }

    fun composed(): Gate = circuit.fold(Gate.I) { acc, (_, g) -> g * acc }

    //gate selection

    val activeCount: Int
        get() = states.count { it.active }

    fun setActive(id: Int, value: Boolean) {
        val i = states.indexOfFirst { it.id == id }
        if (i >= 0) states[i] = states[i].copy(active = value)
    }

    fun setAllActive(value: Boolean) {
        for (i in states.indices) states[i] = states[i].copy(active = value)
    }

    private fun activeIds(): Set<Int> = states.filter { it.active }.map { it.id }.toSet()

    private fun targetsLabel(ids: Set<Int>): String =
        if (ids.size == states.size) ""
        else states.filter { it.id in ids }.joinToString(",") { it.label.removeSurrounding("|", "⟩") }

    private suspend fun applyGate(name: String, g: Gate, ids: Set<Int>) {
        history.add(Applied(name, g, ids, targetsLabel(ids)))
        animateGate(g, ids)
    }

    suspend fun runAll() {
        val ids = activeIds()
        if (busy || circuit.isEmpty() || ids.isEmpty()) return
        busy = true
        try {
            while (circuit.isNotEmpty()) {
                val (name, g) = circuit.removeAt(0)
                applyGate(name, g, ids)
            }
        } finally { busy = false }
    }


    suspend fun runCombined() {
        val ids = activeIds()
        if (busy || circuit.isEmpty() || ids.isEmpty()) return
        busy = true
        try {
            val label = circuit.joinToString(" → ") { it.first }
            val g = composed()
            circuit.clear()
            applyGate(label, g, ids)
        } finally { busy = false }
    }


    suspend fun step() {
        val ids = activeIds()
        if (busy || circuit.isEmpty() || ids.isEmpty()) return
        busy = true
        try {
            val (name, g) = circuit.removeAt(0)
            applyGate(name, g, ids)
        } finally { busy = false }
    }

    suspend fun undo() {
        if (busy || history.isEmpty()) return
        busy = true
        try {
            val item = history.removeAt(history.lastIndex)
            animateGate(item.gate.dagger(), item.ids)
        } finally { busy = false }
    }

    fun reset() {
        if (busy) return
        for (i in states.indices) {
            val s = states[i]
            states[i] = s.copy(
                qubit = s.initial, from = s.initial,
                gate = null, trail = emptyList(), arc = emptyList()
            )
        }
        history.clear()
        progress = 1f
    }
}


//sphere drawing

@Composable
fun BlochCanvas(
    states: List<Tracked>,
    t: Float,
    showTrails: Boolean,
    modifier: Modifier = Modifier
) {
    var yaw by remember { mutableStateOf(0.6) }
    var pitch by remember { mutableStateOf(0.35) }
    val measurer = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurface

    Canvas(
        modifier.pointerInput(Unit) {
            detectDragGestures { _, drag ->
                yaw += drag.x * 0.01
                pitch = (pitch + drag.y * 0.01).coerceIn(-1.4, 1.4)
            }
        }
    ) {
        val c = center
        val r = size.minDimension * 0.36f
        fun pt(x: Double, y: Double, z: Double): Pair<Offset, Double> {
            val x1 = x * cos(yaw) - y * sin(yaw)
            val y1 = x * sin(yaw) + y * cos(yaw)
            val depth = y1 * cos(pitch) - z * sin(pitch)
            val up = y1 * sin(pitch) + z * cos(pitch)
            return Offset(c.x + (x1 * r).toFloat(), c.y - (up * r).toFloat()) to depth
        }

        fun label(text: String, at: Offset, color: Color, fontPx: Float = 14f) {
            val layout = measurer.measure(text, TextStyle(fontSize = fontPx.sp, color = color))
            drawText(layout, topLeft = at - Offset(layout.size.width / 2f, layout.size.height / 2f))
        }


        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFDDE4F2)),
                center = c - Offset(r * 0.35f, r * 0.35f),
                radius = r * 1.5f
            ),
            radius = r, center = c
        )
        drawCircle(ink.copy(alpha = 0.45f), r, c, style = Stroke(2f))

        fun ring(color: Color, f: (Double) -> Triple<Double, Double, Double>) {
            val n = 120
            var prev = f(0.0).let { pt(it.first, it.second, it.third) }
            for (i in 1..n) {
                val cur = f(2 * PI * i / n).let { pt(it.first, it.second, it.third) }
                val front = (prev.second + cur.second) / 2 < 0
                drawLine(color.copy(alpha = if (front) 0.55f else 0.12f), prev.first, cur.first, 1.5f)
                prev = cur
            }
        }
        ring(Color(0xFF3F5FD0)) { u -> Triple(cos(u), sin(u), 0.0) }   // equator
        ring(Color(0xFF6B7794)) { u -> Triple(cos(u), 0.0, sin(u)) }   // xz plane
        ring(Color(0xFF6B7794)) { u -> Triple(0.0, cos(u), sin(u)) }   // yz plane


        val axes = listOf(
            Triple(0.0, 0.0, 1.0) to "|0⟩", Triple(0.0, 0.0, -1.0) to "|1⟩",
            Triple(1.0, 0.0, 0.0) to "|+⟩", Triple(-1.0, 0.0, 0.0) to "|−⟩",
            Triple(0.0, 1.0, 0.0) to "|+i⟩", Triple(0.0, -1.0, 0.0) to "|−i⟩"
        )
        for ((v, text) in axes) {
            val (end, depth) = pt(v.first, v.second, v.third)
            drawLine(ink.copy(alpha = if (depth < 0) 0.5f else 0.18f), c, end, 1.5f)
            val (lp, _) = pt(v.first * 1.18, v.second * 1.18, v.third * 1.18)
            label(text, lp, ink)
        }


        if (showTrails) {
            for (s in states) {
                val visibleArc = when {
                    s.gate == null -> emptyList<V3>()
                    t >= 1f -> s.arc
                    else -> s.arc.take((t * ARC_STEPS).toInt() + 1)
                }
                val pts = s.trail + visibleArc
                if (pts.size >= 2) {
                    var prev = pt(pts[0].x, pts[0].y, pts[0].z).first
                    for (i in 1 until pts.size) {
                        val cur = pt(pts[i].x, pts[i].y, pts[i].z).first
                        val alpha = (0.06f + 0.6f * i / pts.size) * (if (s.active) 1f else 0.4f)
                        drawLine(s.color.copy(alpha = alpha), prev, cur, 3f)
                        prev = cur
                    }
                }
            }
        }

        // state vectors
        for (s in states) {
            val q = s.shown(t)
            val (x, y, z) = q.bloch()
            val (tip, _) = pt(x, y, z)
            val dim = if (s.active) 1f else 0.35f
            val col = s.color.copy(alpha = dim)
            drawLine(col, c, tip, 4f)
            drawCircle(s.color.copy(alpha = 0.25f * dim), 16f, tip)
            drawCircle(col, 8f, tip)
            val nm = if (t >= 1f) q.knownName() else null
            label(if (nm != null) "${s.label} = $nm" else s.label, tip + Offset(0f, -24f), col)
        }

        label("Drag to rotate the view", Offset(110f, size.height - 22f), ink.copy(alpha = 0.45f), 12f)
    }
}

//UI

private val Accent = Color(0xFF3558D8)

val appIcon: BitmapPainter by lazy { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }

@Composable
fun AppHeader() {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF3558D8), Color(0xFF7B5CE0))))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(appIcon, contentDescription = "Bloch sphere", modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Bloch Sphere", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Single-qubit simulator", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            Text(
                "|ψ⟩ = α|0⟩ + β|1⟩",
                color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, fontFamily = FontFamily.Monospace
            )
        }
    }
}
private val CardColor = Color(0xFFF1F4FA)

@Composable
fun Section(title: String, startOpen: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    Card(
        colors = CardDefaults.cardColors(containerColor = CardColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title, style = MaterialTheme.typography.titleMedium,
                    color = Accent, modifier = Modifier.weight(1f)
                )
                Text(if (open) "▾" else "▸", color = Accent, fontSize = 18.sp)
            }
            if (open) content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlochApp() {
    val sim = remember { SimState() }
    val scope = rememberCoroutineScope()

    var theta by remember { mutableStateOf(0f) }
    var phi by remember { mutableStateOf(0f) }
    var angle by remember { mutableStateOf((PI / 2).toFloat()) }
    var ampA by remember { mutableStateOf("1") }
    var ampB by remember { mutableStateOf("i") }
    var ampError by remember { mutableStateOf<String?>(null) }
    var showTrails by remember { mutableStateOf(true) }

    val fixedGates = listOf(
        "X" to Gate.X, "Y" to Gate.Y, "Z" to Gate.Z, "H" to Gate.H,
        "S" to Gate.S, "S†" to Gate.Sdg, "T" to Gate.T, "T†" to Gate.Tdg
    )
    val presets = listOf(
        "|0⟩" to Qubit.Zero, "|1⟩" to Qubit.One, "|+⟩" to Qubit.Plus,
        "|−⟩" to Qubit.Minus, "|+i⟩" to Qubit.PlusI, "|−i⟩" to Qubit.MinusI
    )
    val deg = (angle * 180 / PI).roundToInt()
    val idle = !sim.busy

    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        //LEFT: title,states
        Column(
            Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppHeader()

            //states
            Section("States") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gates apply to the checked states", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { sim.setAllActive(true) }) { Text("All") }
                    TextButton(onClick = { sim.setAllActive(false) }) { Text("None") }
                }
                sim.states.forEachIndexed { i, s ->
                    val (x, y, z) = s.qubit.bloch()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(s.active, { sim.setActive(s.id, it) })
                        Box(Modifier.size(12.dp).background(s.color, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.label + (s.qubit.knownName()?.let { " = $it" } ?: ""))
                            Text(
                                "(${s.qubit.alpha.fmt()})|0⟩ + (${s.qubit.beta.fmt()})|1⟩",
                                fontSize = 12.sp
                            )
                            Text("x=%.2f  y=%.2f  z=%.2f".format(x, y, z), fontSize = 12.sp)
                        }
                        TextButton(onClick = { sim.states.removeAt(i) }) { Text("✕") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(showTrails, { showTrails = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Trails", Modifier.weight(1f))
                    TextButton(onClick = { sim.clearTrails() }) { Text("Clear trails") }
                }
            }

            Section("Add state", startOpen = false) {
                Text("Presets", fontSize = 12.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (name, q) ->
                        OutlinedButton(onClick = { sim.add(q) }) { Text(name) }
                    }
                }

                Text("From Bloch angles", fontSize = 12.sp)
                Text("θ = %.0f°".format(theta * 180 / PI))
                Slider(theta, { theta = it }, valueRange = 0f..PI.toFloat())
                Text("φ = %.0f°".format(phi * 180 / PI))
                Slider(phi, { phi = it }, valueRange = 0f..(2 * PI).toFloat())
                Button(onClick = { sim.add(Qubit.fromAngles(theta.toDouble(), phi.toDouble())) }) {
                    Text("Add from angles")
                }

                Text("From amplitudes  α|0⟩ + β|1⟩  (auto-normalized)", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        ampA, { ampA = it }, label = { Text("α") },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        ampB, { ampB = it }, label = { Text("β") },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
                ampError?.let { Text(it, color = Color(0xFFD32F2F), fontSize = 12.sp) }
                Button(onClick = {
                    val a = parseComplex(ampA)
                    val b = parseComplex(ampB)
                    when {
                        a == null || b == null -> ampError = "Invalid number. Examples: 1, 0.5-0.5i, i, -2i"
                        sqrt(a.absSquared() + b.absSquared()) < 1e-12 -> ampError = "Both amplitudes are zero"
                        else -> { sim.add(Qubit.fromAmplitudes(a, b)); ampError = null }
                    }
                }) { Text("Add from amplitudes") }
            }

        }

        //sphere
        BlochCanvas(sim.states, sim.progress, showTrails, Modifier.weight(1f).fillMaxHeight())

        //RIGHT: gates, circuit, history
        Column(
            Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            //queued gates
            Section("Gates (added to the circuit)") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    fixedGates.forEach { (name, g) -> Button(onClick = { sim.queue(name, g) }) { Text(name) } }
                }
                Text("Angle = $deg°")
                Slider(angle, { angle = it }, valueRange = 0f..(2 * PI).toFloat())
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(onClick = { sim.queue("Rx($deg°)", Gate.rx(angle.toDouble())) }) { Text("Rx") }
                    FilledTonalButton(onClick = { sim.queue("Ry($deg°)", Gate.ry(angle.toDouble())) }) { Text("Ry") }
                    FilledTonalButton(onClick = { sim.queue("Rz($deg°)", Gate.rz(angle.toDouble())) }) { Text("Rz") }
                    FilledTonalButton(onClick = { sim.queue("P($deg°)", Gate.phase(angle.toDouble())) }) { Text("Phase") }
                }
            }

            //circuit
            Section("Circuit") {
                val targets = sim.states.filter { it.active }
                Text(
                    if (targets.isEmpty()) "Check at least one state above"
                    else "Applies to: " + targets.joinToString(", ") { it.label },
                    fontSize = 12.sp,
                    color = if (targets.isEmpty()) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onSurface
                )
                if (sim.circuit.isEmpty()) {
                    Text("(empty, add gates above)", fontSize = 13.sp)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sim.circuit.forEachIndexed { i, (name, _) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (i == 0) Color(0xFFC7D4FF) else Color(0xFFE3E8F3)
                            ) {
                                Text(name, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 13.sp)
                            }
                        }
                    }
                    val m = sim.composed()
                    Text("Combined matrix:", fontSize = 12.sp)
                    Text(
                        "[${m.a.fmt()},  ${m.b.fmt()}]\n[${m.c.fmt()},  ${m.d.fmt()}]",
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp
                    )
                }
                Text("Animation: ${sim.durationMs.roundToInt()} ms per gate", fontSize = 12.sp)
                Slider(sim.durationMs, { sim.durationMs = it }, valueRange = 150f..1800f)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = { scope.launch { sim.runAll() } },
                        enabled = idle && sim.circuit.isNotEmpty() && sim.activeCount > 0
                    ) { Text("Run") }
                    OutlinedButton(
                        onClick = { scope.launch { sim.step() } },
                        enabled = idle && sim.circuit.isNotEmpty() && sim.activeCount > 0
                    ) { Text("Step") }
                    OutlinedButton(
                        onClick = { scope.launch { sim.runCombined() } },
                        enabled = idle && sim.circuit.isNotEmpty() && sim.activeCount > 0
                    ) { Text("As one gate") }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = { sim.unqueue() }, enabled = sim.circuit.isNotEmpty()) { Text("Remove last") }
                    TextButton(onClick = { sim.circuit.clear() }, enabled = sim.circuit.isNotEmpty()) { Text("Clear") }
                }
            }

            //history
            Section("Applied") {
                Text(
                    if (sim.history.isEmpty()) "(nothing yet)" else sim.history.joinToString(" → ") { it.name + (if (it.targets.isEmpty()) "" else "[${it.targets}]") },
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { scope.launch { sim.undo() } },
                        enabled = idle && sim.history.isNotEmpty()
                    ) { Text("Undo") }
                    OutlinedButton(onClick = { sim.reset() }, enabled = idle) { Text("Reset") }
                }
            }
        }
    }
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Bloch Sphere Simulator",
        icon = appIcon,
        state = rememberWindowState(width = 1500.dp, height = 850.dp)
    ) {
        MaterialTheme(
            colorScheme = lightColorScheme(
                primary = Accent,
                onPrimary = Color.White,
                secondary = Color(0xFF5B6B8F),
                surface = Color.White,
                onSurface = Color(0xFF1B2333),
                background = Color.White,
                onBackground = Color(0xFF1B2333)
            )
        ) { BlochApp() }
    }
}