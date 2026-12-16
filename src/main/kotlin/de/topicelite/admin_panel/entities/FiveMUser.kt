package de.topicelite.admin_panel.entities

import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToMany
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import org.hibernate.annotations.Formula
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "fivem_users")
data class FiveMUser(
    @OneToOne
    var user: User = User(),
    var activeChar: String? = null,
    var activeId: String? = null,
    @Formula("CAST(NULLIF(active_id, '') AS DECIMAL(10,0))")
    var activeIdNumeric: Int? = null,
    var activeName: String? = null,
    var firstJoin: LocalDateTime? = null,
    var lastJoin: LocalDateTime? = null,
    var playTime: Long = 0,
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivemuser_fivem_user_names",
        joinColumns = [JoinColumn(name = "fivemuser_id")]
    )
    @Column(name = "fivem_user_names")
    var fivemUserNames: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_licenses1_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "licenses1_ids")
    var licenses1Ids: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_licenses2_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "licenses2_ids")
    var licenses2Ids: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_steam_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "steam_ids")
    var steamIds: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_live_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "live_ids")
    var liveIds: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_xbl_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "xbl_ids")
    var xblIds: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_fivem_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "five_mids")
    var fiveMIds: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_hardware_ids",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    @Column(name = "hardware_ids")
    var hardwareIds: MutableSet<String> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_anticheat_screenshots",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    var anticheatScreenshots: MutableList<AnticheatMedia> = mutableListOf(),

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
        name = "fivem_user_anticheat_videos",
        joinColumns = [JoinColumn(name = "five_muser_id")]
    )
    var anticheatVideos: MutableList<AnticheatMedia> = mutableListOf(),

    @OneToMany(mappedBy = "fiveMUser", cascade = [CascadeType.ALL], fetch = FetchType.LAZY)
    var characterEvents: MutableList<FiveMCharacterEvent> = mutableListOf(),
    @OneToMany(mappedBy = "fiveMUser", cascade = [CascadeType.ALL], fetch = FetchType.LAZY)
    var events: MutableList<FiveMUserEvent> = mutableListOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FiveMUser) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
