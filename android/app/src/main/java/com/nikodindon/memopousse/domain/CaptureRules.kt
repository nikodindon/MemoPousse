package com.nikodindon.memopousse.domain

object CaptureRules {
    const val MAX_LENGTH = 20_000
    fun isValid(text: String): Boolean = text.isNotBlank() && text.length <= MAX_LENGTH
}
