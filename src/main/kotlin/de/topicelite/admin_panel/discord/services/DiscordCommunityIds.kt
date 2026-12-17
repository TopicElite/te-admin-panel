package de.topicelite.admin_panel.discord.services

/**
 * Component and modal IDs of the community panels (prefix `te_cm_`). A role button carries the
 * **button's DB ID**, not the role ID, so changes take effect without resending. No prefix may be
 * the start of another.
 */
object DiscordCommunityIds {
    const val PREFIX = "te_cm_"

    const val VERIFY = "te_cm_verify"
    /** Fallback button when the rules modal is on: rules as an ephemeral message. */
    const val VERIFY_ALT = "te_cm_verifyalt"
    /** Answer button of the fallback message: `te_cm_vans-{token}` (`ok` without a quiz question). */
    const val VERIFY_ANSWER_PREFIX = "te_cm_vans-"
    const val VERIFY_RULES_MODAL = "te_cm_verifydlg"
    const val RULES_ACCEPT_FIELD = "accept"
    const val RULES_QUESTION_FIELD = "question"

    const val ROLE_PREFIX = "te_cm_role-"
    /** Dialog mode: the button opens the selection modal, `te_cm_pick-{panelId}`. */
    const val ROLE_DIALOG_PREFIX = "te_cm_pick-"
    /** Dialog mode fallback: single role buttons as an ephemeral message, `te_cm_list-{panelId}`. */
    const val ROLE_LIST_PREFIX = "te_cm_list-"
    /** Selection modal, `te_cm_pickdlg-{panelId}`. */
    const val ROLE_DIALOG_MODAL_PREFIX = "te_cm_pickdlg-"
    const val ROLE_DIALOG_FIELD = "roles"

    fun roleButton(buttonId: Long) = "$ROLE_PREFIX$buttonId"
    fun roleDialogButton(panelId: Long) = "$ROLE_DIALOG_PREFIX$panelId"
    fun roleListButton(panelId: Long) = "$ROLE_LIST_PREFIX$panelId"
    fun roleDialogModal(panelId: Long) = "$ROLE_DIALOG_MODAL_PREFIX$panelId"
    fun verifyAnswer(token: String) = "$VERIFY_ANSWER_PREFIX$token"
}
