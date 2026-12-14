# Bloch Sphere Simulator


An interactive single-qubit simulator written in Kotlin with Compose Multiplatform for Desktop. Visualize quantum states on the Bloch sphere, chain gates into circuits, and watch the state vectors rotate in real time.
<img width="975" height="552" alt="image" src="https://github.com/user-attachments/assets/0d16b0b5-a9e7-4099-bd9b-6648cad44192" />

## Features

- Multiple states on one sphere, drawn as colored arrows (draggable 3D view, faded back side)
- Create states from presets (`|0⟩ |1⟩ |+⟩ |−⟩ |+i⟩ |−i⟩`), from θ/φ sliders, or from complex amplitudes (e.g. `0.5-0.5i`, auto-normalized)
- Select which states a gate affects; select all/none, delete states
- Build a circuit from a gate queue and run it **step by step**, **animated**, or **as one combined gate**
- Live display of the combined circuit matrix (handy for checking identities)
- Gate history with **Undo** (applies the inverse gate) and **Reset**
- Smooth animation along the rotation axis, adjustable speed (150–1800 ms/gate), optional fading trails

## Theory in brief

A qubit is `|ψ⟩ = α|0⟩ + β|1⟩` with `|α|² + |β|² = 1`. The Bloch vector is computed directly from the amplitudes:

```
x = 2·Re(αβ*)    y = 2·Im(αβ*)    z = |α|² − |β|²
```

Every single-qubit gate is a 2×2 unitary matrix and acts as a rotation of the sphere around some axis. Gates compose by matrix multiplication; the rightmost gate acts first: `(B·A)|ψ⟩ = B(A|ψ⟩)`.

## Usage

The window has three columns:

| Left | Center | Right |
|------|--------|-------|
| **States** list and **Add state** panel | The Bloch sphere (drag to rotate) | **Gates**, **Circuit**, **Applied** panels |

Every panel can be collapsed by clicking its title.

1. Add or select states on the left.
2. Click gates on the right to queue them in the **Circuit**. Rotation and phase gates use the **Angle** slider (0–360°).
3. Press **Run**, **Step**, or **As one gate**.
4. Use **Undo** / **Reset** to go back, **Trails** to toggle motion trails.

## Available gates


| Gate | Matrix | Bloch sphere effect |
|------|--------|---------------------|
| X | `[[0, 1], [1, 0]]` | π rotation about x |
| Y | `[[0, −i], [i, 0]]` | π rotation about y |
| Z | `[[1, 0], [0, −1]]` | π rotation about z |
| H | `(1/√2)·[[1, 1], [1, −1]]` | π rotation about (x+z)/√2 |
| S / S† | `diag(1, ±i)` | ±π/2 about z |
| T / T† | `diag(1, e^(±iπ/4))` | ±π/4 about z |
| Rx(θ) | `[[cos θ/2, −i sin θ/2], [−i sin θ/2, cos θ/2]]` | θ about x |
| Ry(θ) | `[[cos θ/2, −sin θ/2], [sin θ/2, cos θ/2]]` | θ about y |
| Rz(θ) | `diag(e^(−iθ/2), e^(iθ/2))` | θ about z |
| Phase(θ) | `diag(1, e^(iθ))` | θ about z (differs from Rz only by a global phase) |

An identity gate `I` also exists in code only.

## Project structure

Source lives in the `org.quantum.blochsim` package (`desktopApp` module):

| File | Purpose |
|------|---------|
| `Complex.kt` | Immutable complex number class with arithmetic, conjugate, modulus, `polar()` |
| `Qubit.kt` | `Qubit(alpha, beta)` with normalization check, preset states, `fromAngles`, `fromAmplitudes`, `bloch()` |
| `Gate.kt` | 2×2 complex matrix: `apply`, `times`, `dagger`, `isUnitary`, `partial(t)`, standard and parametric gates |
| `Main.kt` | UI and simulation state (`SimState`, `BlochCanvas`, `BlochApp`) |
| `GateTest.kt` | Unit tests |

**Design notes**

- Gates are values (not `applyX()`-style functions), so they can be queued, multiplied, tested, and used to generate the buttons from a list.
- Animation: every single-qubit unitary can be written as a rotation `U = e^(iγ)·(cos(α/2)·I − i·sin(α/2)·(n·σ))`. `Gate.partial(t)` returns the fraction `t` of that rotation (`t = 0` identity, `t = 1` the gate itself), with smoothstep timing and the angle capped at π for the shortest path. That's why H follows a curved path.
- Rendering: Bloch coordinates are projected onto the plane using the current view angles; depth controls the opacity of the back half.

## Tech stack

- Kotlin (JVM)
- Compose Multiplatform for Desktop + Material3
- kotlinx-coroutines (Swing) for animation
- kotlin-test + JUnit Platform
- Gradle (Kotlin DSL) with the Compose Gradle plugin (also builds a Windows package with a bundled JRE)

## Testing

18 unit tests (`GateTest.kt`), all passing:

- **Unitarity and normalization** for every gate
- **Known identities:** X² = Y² = Z² = H² = I, S² = Z, T² = S, S·S† = I, HXH = Z, HZH = X
- **Rotation gates:** zero angle is identity, same-axis angles add, Rx(π) ≡ X up to global phase
- **State action:** X|0⟩ = |1⟩, H|0⟩ = |+⟩, Z|+⟩ = |−⟩, S|+⟩ = |+i⟩, Ry(π/2)|0⟩ points along +x (catches sign errors)
- **Multiplication order:** Z·H ≠ H·Z
- **State creation:** preset vectors, `fromAngles`, `fromAmplitudes` normalization, rejection of invalid states
- **Complex arithmetic:** e.g. (3+2i)(1+4i) = −5+14i

## Build and run

```bash
./gradlew :desktopApp:run     # run the app
./gradlew :desktopApp:test    # run the tests
```
