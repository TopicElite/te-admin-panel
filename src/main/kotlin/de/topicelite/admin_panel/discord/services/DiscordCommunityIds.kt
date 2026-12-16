package de.topicelite.admin_panel.discord.services

/**
 * Component- und Modal-IDs der Community-Panels (Präfix `te_cm_`). Im Rollen-Button steckt die
 * **DB-ID des Buttons**, nicht die Rollen-ID — Änderungen wirken so ohne Neu-Senden. Kein Präfix
 * darf Anfang eines anderen sein.
 */
object DiscordCommunityIds {
    const val PREFIX = "te_cm_"

    const val VERIFY = "te_cm_verify"
    /** Ausweich-Button bei eingeschaltetem Regel-Fenster: Regeln als ephemere Nachricht. */
    const val VERIFY_ALT = "te_cm_verifyalt"
    /** Antwort-Button der Ausweich-Nachricht: `te_cm_vans-{token}` (`ok` ohne Kontrollfrage). */
    const val VERIFY_ANSWER_PREFIX = "te_cm_vans-"
    /** Modal „Regeln bestätigen“. */
    const val VERIFY_RULES_MODAL = "te_cm_verifydlg"
    const val RULES_ACCEPT_FIELD = "accept"
    const val RULES_QUESTION_FIELD = "question"

    const val ROLE_PREFIX = "te_cm_role-"
    /** Dialog-Modus: Button öffnet das Auswahl-Fenster, `te_cm_pick-{panelId}`. */
    const val ROLE_DIALOG_PREFIX = "te_cm_pick-"
    /** Dialog-Modus, Ausweichweg: einzelne Rollen-Buttons als ephemere Nachricht, `te_cm_list-{panelId}`. */
    const val ROLE_LIST_PREFIX = "te_cm_list-"
    /** Modal des Auswahl-Fensters, `te_cm_pickdlg-{panelId}`. */
    const val ROLE_DIALOG_MODAL_PREFIX = "te_cm_pickdlg-"
    const val ROLE_DIALOG_FIELD = "roles"

    fun roleButton(buttonId: Long) = "$ROLE_PREFIX$buttonId"
    fun roleDialogButton(panelId: Long) = "$ROLE_DIALOG_PREFIX$panelId"
    fun roleListButton(panelId: Long) = "$ROLE_LIST_PREFIX$panelId"
    fun roleDialogModal(panelId: Long) = "$ROLE_DIALOG_MODAL_PREFIX$panelId"
    fun verifyAnswer(token: String) = "$VERIFY_ANSWER_PREFIX$token"
}
