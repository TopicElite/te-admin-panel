package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.PublishState
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Crafting category (`Config.Categories = { ['key'] = { Label, Jobs } }`). Jobs are always empty, so the
 * generator writes `Jobs = {}`.
 */
@Entity
@Table(name = "craft_categories")
data class CraftCategory(
    @Column(nullable = false, unique = true)
    var catKey: String = "",
    var label: String = "",
    var sortOrder: Int = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * Crafting recipe (`Config.Recipes = { {...} }`), fully structured: Amount/AmountRange(min,max)/Time/
 * SuccessRate as fields, ingredients as child rows.
 */
@Entity
@Table(name = "craft_recipes")
data class CraftRecipe(
    var categoryKey: String = "",
    var itemName: String = "",
    var label: String = "",
    var amount: Int? = null,
    var amountMin: Int? = null,
    var amountMax: Int? = null,
    @Column(name = "time_seconds")
    var time: Int? = null,
    var successRate: Int? = null,
    var sortOrder: Int = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * Crafting workbench/location (`Config.Workbenches = { {...} }`): location (coords), categories
 * (categoriesText) and allowed jobs (jobsText, empty = all).
 */
@Entity
@Table(name = "craft_workbenches")
data class CraftWorkbench(
    var label: String = "",
    /** `x|y|z`. */
    var coordsText: String? = null,
    /** One job per line (empty = all jobs allowed). */
    @Column(length = Length.LONG32)
    var jobsText: String? = null,
    /** One category key per line. */
    @Column(length = Length.LONG32)
    var categoriesText: String? = null,
    var noCrime: Boolean = false,
    var noState: Boolean = false,
    var sortOrder: Int = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

@Entity
@Table(name = "craft_ingredients")
data class CraftIngredient(
    @ManyToOne
    var recipe: CraftRecipe = CraftRecipe(),
    var itemName: String = "",
    var count: Int = 0,
    var sortOrder: Int = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
