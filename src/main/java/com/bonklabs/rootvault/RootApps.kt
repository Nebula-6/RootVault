package com.bonklabs.rootvault

data class RootApp(val displayName: String, val pkg: String)

object RootApps {
    val KNOWN = listOf(
        RootApp("Tiramisu", "tir.am.isu"),
        RootApp("Tiramisu", "com.justbytee.tiramisu"),
        RootApp("SukiSU Nova", "com.sukisu.nova"),
        RootApp("Singularity", "com.lumince.singularity"),
        RootApp("Root Beer (Lantern)", "com.rootbeergroup.rootbeer"),
    )

    val EXPLOIT_PKGS = listOf(
        "tir.am.isu",
        "com.justbytee.tiramisu",
        "com.raspsu.app",
        "com.lumi.singularity",
        "com.lumince.singularity",
        "com.rootbeergroup.rootbeer",
    )

    val ROOT_MANAGER_PKGS = listOf(
        "com.sukisu.nova",
        "com.sukisu.ultra",
        "com.resukisu.resukisu",
        "com.topjohnwu.magisk",
        "com.singularity.magisk",
        "io.github.vvb2060.magisk",
        "eu.chainfire.supersu",
        "com.noshufou.android.su",
        "com.koushikdutta.superuser",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "me.bmax.apatch",
        "org.matrix.vector.manager",
    )

    val TMP_LEFTOVERS = listOf(
        "/data/local/tmp/tiramisu",
        "/data/local/tmp/.tiramisu",
        "/data/local/tmp/.tcmd",
        "/data/local/tmp/run-out.txt",
        "/data/local/tmp/tiramisu-q2",
        "/data/local/tmp/mochi",
        "/data/local/tmp/mochi.log",
        "/data/local/tmp/q2.log",
        "/data/local/tmp/q2root.log",
        "/data/local/tmp/frida-server",
        "/data/local/tmp/.raspsu",
        "/data/local/tmp/.rh",
        "/data/local/tmp/fugu",
        "/data/local/tmp/dfpoison",
        "/data/local/tmp/e2e.dex",
        "/data/local/tmp/magisk.apk",
        "/data/local/tmp/singularity_magisk.sh",
        "/data/local/tmp/singularity_usb_switches",
        "/data/local/tmp/singularity_usb_pause",
        "/data/local/tmp/kugel_q2",
        "/data/local/tmp/kugel.log",
        "/data/local/tmp/payload_chain.sh",
        "/data/local/tmp/payload_chain.log",
        "/data/local/tmp/stager.log",
        "/data/local/tmp/stager.err",
        "/data/local/tmp/rdbg_cred.ko",
        "/data/local/tmp/uv.ko",
        "/data/local/tmp/flip.ko",
        "/data/local/tmp/cfg_patched.bin",
        "/data/local/tmp/out_inject.spec",
        "/data/local/tmp/out_libas.spec",
        "/data/local/tmp/out_cfg.spec",
        "/data/local/tmp/out_cfg_pe.spec",
        "/data/local/tmp/hide_mc2.pid",
        "/data/local/tmp/hide_mc2.log",
        "/data/local/tmp/empty_mc2.so",
        "/data/local/tmp/meta-horizonos.glb",
        "/data/local/tmp/StartupSoundOverlay.apk",
        "/data/local/tmp/gamepad_toggle.sh",
        "/data/local/tmp/gamepad-cache-patched.txt",
        "/data/local/tmp/persistent_port.sh",
        "/data/local/tmp/remove_modules.sh",
        "/data/local/tmp/soft_reboot.sh",
        "/data/local/tmp/disable_ota.sh",
        "/data/local/tmp/bootanimation.sh",
        "/data/adb/sound_overlay",
    )

    fun dataPath(pkg: String): String = "/data/data/$pkg"

    fun nameFor(pkg: String): String = KNOWN.firstOrNull { it.pkg == pkg }?.displayName ?: pkg
}

enum class DisableOutcome { MAGISK, NON_PERSISTENT }
