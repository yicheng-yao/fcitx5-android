plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.aboutlibraries) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
}

tasks.register("clean", Delete::class) {
    delete(rootProject.layout.buildDirectory)
}

// Apply our local patches to upstream submodules before native builds start.
// CI checks out pristine submodules on every run, so the patch cannot live as
// an uncommitted change inside the libime submodule itself.
fun applySubmodulePatch(submodulePath: String, patchPath: String) {
    val submoduleDir = file(submodulePath)
    val patchFile = file(patchPath)
    if (!submoduleDir.resolve(".git").exists() || !patchFile.isFile) {
        return
    }
    fun gitApply(vararg args: String): Pair<Int, String> {
        val command = listOf("git", "-C", submoduleDir.absolutePath, "apply") +
            args.toList() + patchFile.absolutePath
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        return process.waitFor() to output
    }
    if (gitApply("--reverse", "--check").first == 0) {
        return
    }
    val (exitCode, output) = gitApply()
    if (exitCode != 0) {
        throw GradleException("Failed to apply $patchPath to $submodulePath:\n$output")
    }
}

applySubmodulePatch(
    "lib/libime/src/main/cpp/libime",
    "patches/libime-exact-pinyin-first.patch",
)
