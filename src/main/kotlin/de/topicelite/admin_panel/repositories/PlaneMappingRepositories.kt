package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.entities.PlaneDeployStageMapping
import de.topicelite.admin_panel.entities.PlaneForumTag
import de.topicelite.admin_panel.entities.PlaneProject
import de.topicelite.admin_panel.entities.PlaneState
import org.springframework.data.jpa.repository.JpaRepository

interface PlaneForumTagRepository : JpaRepository<PlaneForumTag, String>

interface PlaneProjectRepository : JpaRepository<PlaneProject, String>

interface PlaneStateRepository : JpaRepository<PlaneState, String>

interface PlaneDeployStageRepository : JpaRepository<PlaneDeployStageMapping, PlaneDeployStage>
