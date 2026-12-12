package com.c7c9d5.engine

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TurboModeProviderTest {

    private val provider = TurboModeProvider(
        context = null,
        commandRunner = { 0 to "ok" }
    )

    @Test
    fun allowlistPermitsReadOnlyFindStatAndTouchDestination() {
        provider.validateCommand(listOf("find", "/sdcard/DCIM", "-type", "f"))
        provider.validateCommand(listOf("stat", "-c", "%Y", "/sdcard/DCIM/IMG_001.jpg"))
        provider.validateCommand(listOf("touch", "-d", "2024-05-19T14:30:22Z", "/sdcard/Download/c7c9d5Drop/photo.jpg"))
    }

    @Test
    fun allowlistRejectsDestructiveCommandsAndFlagsAndMetacharacters() {
        val forbidden = listOf(
            listOf("rm", "-rf", "/sdcard/DCIM"),
            listOf("mv", "/sdcard/a.jpg", "/sdcard/b.jpg"),
            listOf("unlink", "/sdcard/a.jpg"),
            listOf("dd", "if=/dev/zero", "of=/sdcard/a"),
            listOf("find", "/sdcard/DCIM", "-delete"),
            listOf("find", "/sdcard/DCIM", "-exec", "rm", "{}", ";"),
            listOf("stat", "/sdcard/DCIM/a.jpg; rm -rf /sdcard"),
            listOf("touch", "/sdcard/newfile.txt")
        )
        for (cmd in forbidden) {
            try {
                provider.validateCommand(cmd)
                fail("Expected SecurityException for forbidden command: $cmd")
            } catch (se: SecurityException) {
                assertTrue(se.message!!.isNotBlank())
            }
        }
    }
}
