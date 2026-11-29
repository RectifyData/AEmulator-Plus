package app.aemu.core

import java.io.File

/**
 * Android 2.x linkers map a library that has no prelink tag at the fixed address 0x40000000 and fail when they do not get
 * exactly that address ("alloc_mem_region: OOPS: cannot map library 'libashmemshim.so'. no vspace available."). The stock
 * qemu-user puts the guest stack there. libqemu_*_xperiaplay.so are the same translators with the guest mmap/stack base
 * moved to 0x60000000. They are used only for an image whose guest hit that error; a marker file in the image directory
 * remembers it, so every other image keeps the stock translator.
 */
object QemuFallback {
    const val ERROR = "no vspace available"
    private const val MARKER = "qemu.xperiaplay"

    private fun marker(paths: VmPaths) = File(paths.dir, MARKER)

    fun choices(img: GuestImage, paths: VmPaths): List<String> {
        if (img.arch != GuestArch.ARM || img.engine == Engine.N64) return emptyList()
        val engine = img.engine
        val names = mutableListOf(engine.qemu, engine.qemuXperiaPlay)
        if (engine == Engine.KK && img.api in 1..2) names += LegacyFirmware.API1_TRANSLATOR
        if (engine == Engine.KK && LegacyFirmware.isPreRelease(img.release)) names += LegacyFirmware.PRE_RELEASE_TRANSLATOR
        if (engine == Engine.KK) names += TranslatorPackages.catalog.filter { it.supports(img) }.map { it.id }
        return names.distinct().filter { paths.nativeBin(it).canExecute() }
    }

    fun automatic(img: GuestImage, paths: VmPaths): String {
        val engine = img.engine
        return if (img.arch != GuestArch.ARM) img.arch.translator(engine)
        // pre-1.0 images only: the translator with read-implies-exec (see LegacyFirmware.PRE_RELEASE_TRANSLATOR)
        else if (LegacyFirmware.isPreRelease(img.release) && paths.nativeBin(LegacyFirmware.PRE_RELEASE_TRANSLATOR).canExecute()) LegacyFirmware.PRE_RELEASE_TRANSLATOR
        // Android 1.0 / 1.1: the translator whose fb0 reports a second page (see LegacyFirmware.API1_TRANSLATOR)
        else if (img.api in 1..2 && engine == Engine.KK && paths.nativeBin(LegacyFirmware.API1_TRANSLATOR).canExecute()) LegacyFirmware.API1_TRANSLATOR
        else if (enabled(paths) && paths.nativeBin(engine.qemuXperiaPlay).canExecute()) engine.qemuXperiaPlay else engine.qemu
    }

    fun recommendation(img: GuestImage, paths: VmPaths): String {
        if (img.engine == Engine.N64 && img.arch == GuestArch.ARM && img.abi == "arm64-v8a")
            return "Native ARM64. The guest’s 64-bit programs run directly."
        if (img.arch == GuestArch.ARM && img.settings.native32 && CpuInfo.hasAArch32)
            return "Native ARM32. Hardware execution is enabled on this host."
        val name = if (img.engine == Engine.N64) img.arch.n64Lib64 ?: img.arch.n64Lib32
            else automatic(img, paths)
        if (!paths.nativeBin(name).canExecute()) return "Required translator $name is missing from this installation."
        val reason = when (name) {
            LegacyFirmware.PRE_RELEASE_TRANSLATOR -> "Supports executable heap mappings used by this early runtime."
            LegacyFirmware.API1_TRANSLATOR -> "Provides the two-page framebuffer expected by this release."
            img.engine.qemuXperiaPlay -> "This VM previously encountered the linker address conflict handled by this variant."
            else -> "Default for this guest architecture and engine."
        }
        return "$name. $reason"
    }

    fun enabled(paths: VmPaths): Boolean = marker(paths).exists()

    fun enable(paths: VmPaths): Boolean = runCatching { marker(paths).writeText("1"); true }.getOrDefault(false)

    /** True when [text] (a service log) contains the linker error. */
    fun isLinkFailure(text: String): Boolean = text.contains(ERROR) && text.contains("cannot map library")

    /** The part of a service log written by its last start (sections are headed "=== name time ==="). */
    fun lastRun(logText: String, name: String): String = logText.substringAfterLast("=== $name ", logText)
}
