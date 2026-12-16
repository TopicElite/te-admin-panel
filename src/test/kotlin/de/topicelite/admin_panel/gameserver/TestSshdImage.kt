package de.topicelite.admin_panel.gameserver

import org.testcontainers.images.builder.ImageFromDockerfile

/**
 * The sshd image of the SSH tests ([de.topicelite.admin_panel.gameserver.files.SshFileAccessTest],
 * [de.topicelite.admin_panel.gameserver.transfer.TransferStrategiesTest]): Debian with openssh-server and rsync and a
 * user `panel`. Named and kept after the run, so Docker's build cache serves it from the second run on; before, both
 * classes built their own image with `apt-get install` in every CI run (about 20 s each). Raise the tag when the
 * Dockerfile changes.
 */
object TestSshdImage {
    fun create(): ImageFromDockerfile = ImageFromDockerfile("te-test-sshd:1", false).withDockerfileFromBuilder { builder ->
        builder.from("debian:12-slim")
            .run("apt-get update && apt-get install -y --no-install-recommends openssh-server rsync && rm -rf /var/lib/apt/lists/*")
            .run("mkdir -p /run/sshd && useradd --create-home --shell /bin/bash panel")
            .cmd("/usr/sbin/sshd", "-D", "-e")
            .build()
    }
}
