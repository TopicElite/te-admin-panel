package de.topicelite.admin_panel.models.fiveMDatabase

import com.fasterxml.jackson.annotation.JsonProperty

data class Account(
    val bank: Long,
    val money: Long,
    /** `null` = the server maps no black money (QBCore/Qbox keep it as an item): the pages leave it out. */
    @JsonProperty("black_money")
    val blackMoney: Long? = null,
)
