package io.github.mgarmash.filex.model

data class Account(
    val userId: Long,
    val email: String,
    val username: String,
    val locale: String?,
)
