package com.shadow.nocturne

data class UserPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<Long> = emptyList()
)
