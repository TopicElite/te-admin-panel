package de.topicelite.admin_panel.services.devserver

/**
 * A resource the button "Restart script" of a generated-config page may restart on the test server
 * (`POST /fivem/devserver/restart-resource`, fragment `fragments/devserver`). The core knows its own pages; a script
 * module with a page of its own adds a bean. [target] is the form value, [origin] the page to return to.
 */
interface DevRestartTarget {
    val target: String
    val resource: String
    val origin: String
}
