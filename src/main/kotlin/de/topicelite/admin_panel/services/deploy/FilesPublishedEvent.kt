package de.topicelite.admin_panel.services.deploy

/**
 * Published after a deploy request brought generated files to the default target server ([paths] relative to
 * the resources folder, as in the request). Script modules that generate a file of their own mark their entries
 * as published when their file is among [paths]; the core does not know them. Sent synchronously, inside the
 * request that finished the transfer.
 */
data class FilesPublishedEvent(val paths: List<String>)
