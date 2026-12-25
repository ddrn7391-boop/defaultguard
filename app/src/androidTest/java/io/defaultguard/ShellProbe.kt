package io.defaultguard

import android.content.*

/** Entry point only for an isolated disposable API 36 emulator, run via adb shell. */
object ShellProbe {
    @JvmStatic fun main(args: Array<String>) {
        require(android.os.Process.myUid() == 2000)
        val target = ComponentName("io.fixture.first", "io.fixture.Reader")
        val candidates = args.drop(1).mapNotNull { ComponentName.unflattenFromString(it) }.toTypedArray()
        check(target in candidates) { "fixture not found: ${candidates.toList()}" }
        val result = Shell().applyChoice(args.first(), target, candidates,
            IntentFilter.MATCH_CATEGORY_TYPE + IntentFilter.MATCH_ADJUSTMENT_NORMAL, 0)
        println("SHELL_RESULT=" + result.ifEmpty { "request accepted" })
    }
}
