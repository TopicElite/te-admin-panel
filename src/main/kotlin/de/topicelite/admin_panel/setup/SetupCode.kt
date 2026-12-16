package de.topicelite.admin_panel.setup

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/** Why a setup code was issued. */
enum class SetupPurpose {
    /** First start: no login provider configured. */
    SETUP,

    /** Requested on the server (file `recover` or `--panel.recover=true`), e.g. after a rotated secret. */
    RECOVERY,
}

/**
 * One issued setup code (table `panel_setup_code`). Only the SHA-256 hash of the code is stored.
 * The newest row that is neither [completedAt] nor [invalidatedAt] is the open setup flow.
 *
 * Life cycle: issued → [redeemedAt] (first correct entry, opens a 30-minute setup session) →
 * [completedAt] (probe login of an owner). A new start or a new code sets [invalidatedAt].
 */
@Entity
@Table(name = "panel_setup_code")
class SetupCode(
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    var purpose: SetupPurpose = SetupPurpose.SETUP,
    @Column(nullable = false, length = 64)
    var codeHash: String = "",
    @Column(nullable = false)
    var createdAt: LocalDateTime = utcNow(),
    @Column(nullable = false)
    var expiresAt: LocalDateTime = utcNow(),
    var redeemedAt: LocalDateTime? = null,
    var completedAt: LocalDateTime? = null,
    var invalidatedAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val open: Boolean get() = completedAt == null && invalidatedAt == null

    /** Never prints the hash. */
    override fun toString(): String = "SetupCode($id, $purpose)"

    override fun equals(other: Any?): Boolean = other is SetupCode && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
}

interface SetupCodeRepository : JpaRepository<SetupCode, Long> {
    fun findFirstByOrderByIdDesc(): SetupCode?
}
