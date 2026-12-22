package com.example.restorationai

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
