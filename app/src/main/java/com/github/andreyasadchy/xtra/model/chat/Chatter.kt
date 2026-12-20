package com.github.andreyasadchy.xtra.model.chat


class Chatter(
    val name: String?,
    val login: String? = name?.lowercase(),
    var alias: String? = null,
    @Volatile var userId: String? = null,
    @Volatile var color: String? = null,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Chatter

        return name == other.name
    }

    override fun hashCode(): Int {
        return name.hashCode()
    }

    override fun toString(): String {
        val target = login?.takeIf { it.isNotBlank() } ?: name.orEmpty()
        return "@" + if (name.equals(target, ignoreCase = true)) name else target
    }
}
