package de.topicelite.admin_panel.models.fiveMDatabase

import java.time.LocalDate
import java.time.LocalDateTime

data class User(
    val identifier: String,
    val firstName: String,
    val lastName: String,
    val dateOfBirth: LocalDate,
    val phoneNumber: String?,
    val job: String,
    val jobLabel: String? = null,
    val jobGrade: Int,
    val gang: String?,
    val gangRank: String?,
    val lastLogin: LocalDateTime?,
    val account: Account,
    /** Slot of the character (`GameCharacter.slot`); `null` when the server knows none. */
    val slot: Int? = null,
)
