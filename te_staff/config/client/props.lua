-- Bones of the ped for the prop editor, in the order of the editor (PgUp/PgDn). Names come from the locales
-- (propeditor.bone.<name>).
-- ⚠️ `id` is the bone TAG, not the bone index: AttachEntityToEntity needs GetPedBoneIndex(ped, id) at runtime, the
-- index depends on the ped. The editor drops tags the ped has no bone for (GetPedBoneIndex == -1), so a wrong tag
-- does not show at all instead of parking the prop silently at the ped's origin.
Config.PropBones = {
    { id = 28422, name = 'IK_R_Hand' },
    { id = 60309, name = 'IK_L_Hand' },
    { id = 57005, name = 'SKEL_R_Hand' },
    { id = 18905, name = 'SKEL_L_Hand' },
    { id = 31086, name = 'SKEL_Head' },
    { id = 39317, name = 'SKEL_Neck_1' },
    { id = 24818, name = 'SKEL_Spine3' },
    { id = 24817, name = 'SKEL_Spine2' },
    { id = 24816, name = 'SKEL_Spine1' },
    { id = 23553, name = 'SKEL_Spine0' },
    { id = 57597, name = 'SKEL_Spine_Root' },
    { id = 11816, name = 'SKEL_Pelvis' },
    { id = 51826, name = 'SKEL_R_Thigh' },
    { id = 58271, name = 'SKEL_L_Thigh' },
    { id = 28252, name = 'SKEL_R_Forearm' },
    { id = 61163, name = 'SKEL_L_Forearm' },
    { id = 40269, name = 'SKEL_R_UpperArm' },
    { id = 45509, name = 'SKEL_L_UpperArm' },
    { id = 10706, name = 'SKEL_R_Clavicle' },
    { id = 64729, name = 'SKEL_L_Clavicle' },
    { id = 52301, name = 'SKEL_R_Foot' },
    { id = 14201, name = 'SKEL_L_Foot' },
    { id = 0,     name = 'SKEL_ROOT' },
}

-- steps the mouse wheel goes through in the editor
Config.PropEditorSteps = {
    pos = { 0.001, 0.005, 0.01, 0.05, 0.1 },
    rot = { 0.1,   0.5,   1.0,  5.0,  15.0 },
}

-- limits, so a slipped value does not push the prop out of sight
Config.PropEditorLimits = {
    pos = 5.0,   -- +/- metres per axis
}
