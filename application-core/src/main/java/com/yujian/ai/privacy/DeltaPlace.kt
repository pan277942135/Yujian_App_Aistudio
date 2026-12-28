package com.yujian.ai.privacy

object DeltaPlace {
    fun clean(value: String) = value.trim().replace(Regex("\\R+"), " ")
    fun valid(value: String) = clean(value).let { it.codePointCount(0, it.length) in 1..40 }
    fun display(present: Boolean, value: String?, legacy: String?) =
        (if (present) value else legacy)?.takeIf { it.isNotBlank() }
    fun fresh(start: Long, fix: Long, now: Long) = start > 0 && fix in start..now
}
