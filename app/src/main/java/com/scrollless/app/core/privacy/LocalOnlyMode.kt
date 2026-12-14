package com.scrollless.app.core.privacy

/** The source of truth for whether cloud dispatch is permitted. */
fun interface LocalOnlyMode {
    fun isEnabled(): Boolean
}

class DefaultLocalOnlyMode : LocalOnlyMode {
    override fun isEnabled(): Boolean = false
}
