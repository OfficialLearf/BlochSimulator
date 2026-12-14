package org.quantum.blochsim

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform