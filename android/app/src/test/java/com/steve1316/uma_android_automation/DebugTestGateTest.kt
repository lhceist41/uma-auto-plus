package com.steve1316.uma_android_automation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.File

/** Registry and call-site guards complement DiagnosticLaunchTest's behavioral coverage. */
@DisplayName("Debug-test diagnostic gate")
class DebugTestGateTest {
    @Nested
    @DisplayName("registry stays in sync (source guard)")
    inner class RegistrySync {
        @Test
        fun `ALL_KEYS mirrors the Debug Settings debugTestKeys UI list exactly`() {
            assertEquals(uiDebugTestKeys(), DebugTestGate.ALL_KEYS.toSet(), "DebugTestGate.ALL_KEYS must mirror DebugSettings debugTestKeys")
        }

        @Test
        fun `every Campaign startTests handler key is registered in ALL_KEYS`() {
            val campaign = repoFile("android/app/src/main/java/com/steve1316/uma_android_automation/bot/Campaign.kt").readText()
            val fnKeys = Regex("\"(debugMode_start\\w+)\" to ").findAll(campaign).map { it.groupValues[1] }.toSet()
            assertTrue(fnKeys.isNotEmpty(), "the Campaign fnMap should register debug tests")
            assertTrue(DebugTestGate.ALL_KEYS.containsAll(fnKeys), "every Campaign fnMap debug-test key must be in ALL_KEYS: missing ${fnKeys - DebugTestGate.ALL_KEYS.toSet()}")
        }
    }

    @Nested
    @DisplayName("Game.kt fail-closed wiring (source guard)")
    inner class GameWiring {
        private val game by lazy { repoFile("android/app/src/main/java/com/steve1316/uma_android_automation/bot/Game.kt").readText().replace("\r\n", "\n") }

        @Test
        fun `the immutable selection is checked before startTests`() {
            val resolve = game.indexOf("if (diagnosticSelection?.key == null) return null")
            val startTests = game.indexOf("task.startTests()")
            assertTrue(resolve in 0 until startTests, "dispatch must use the frozen selection")
        }

        @Test
        fun `a requested-but-unran diagnostic fails closed before normal navigation`() {
            val gate = game.indexOf("runDiagnostic()?.let { return it }")
            val navigation = game.indexOf("warnOnRacingConfigDrift()", gate)
            assertTrue(gate >= 0 && navigation > gate)
            assertTrue(game.contains("check(task.startTests())"), "missing handler must reject")
        }
    }

    @Nested
    @DisplayName("StartModule launch cleanup (source and behavioral guards)")
    inner class StartLaunchCleanup {
        private val startModule by lazy {
            repoFile("android/app/src/main/java/com/steve1316/uma_android_automation/StartModule.kt").readText().replace("\r\n", "\n")
        }

        @Test
        fun `startProjection checks startActivityForResult and cancels the pending gate on failure`() {
            val start = startModule.indexOf("private fun startProjection()")
            val end = startModule.indexOf("private fun stopProjection()", start)
            assertTrue(start >= 0 && end > start, "Could not locate startProjection() in StartModule.kt")
            val body = startModule.substring(start, end)
            assertTrue(body.contains("startProjectionWithCleanup"), "startProjection() must route through startProjectionWithCleanup:\n$body")
        }

        @Test
        fun `permission dialogs in readyCheck run on the UI thread and never dereference a null currentActivity`() {
            for (fnName in listOf("checkForOverlayPermission", "checkForAccessibilityPermission", "checkForBatteryOptimization")) {
                val start = startModule.indexOf("private fun $fnName()")
                val end = startModule.indexOf("\n    }", start)
                assertTrue(start >= 0 && end > start, "Could not locate $fnName in StartModule.kt")
                val body = startModule.substring(start, end)
                assertTrue(body.contains("runOnUiThread"), "$fnName must show its AlertDialog on the UI thread:\n$body")
                assertTrue(
                    body.contains("activity.isFinishing || activity.isDestroyed"),
                    "$fnName must skip showing an AlertDialog if the activity is finishing or destroyed:\n$body",
                )
                assertTrue(
                    !body.contains("AlertDialog.Builder(this.reactApplicationContext.currentActivity)"),
                    "$fnName must pass a non-null local activity into AlertDialog.Builder:\n$body",
                )
            }
        }

        @Test
        fun `start() cancels DebugTestGate if startup throws before projection launches`() {
            val start = startModule.indexOf("fun start(launchId: String)")
            val end = startModule.indexOf("private fun refuseStartForDatabase()", start)
            assertTrue(start >= 0 && end > start, "Could not locate start(launchId) in StartModule.kt")
            val body = startModule.substring(start, end)
            assertTrue(body.contains("runGuardedStart("), "start() must delegate to runGuardedStart:\n$body")

            val payload =
                org.json.JSONObject()
                    .put("key", org.json.JSONObject.NULL)
                    .put("scenario", "URA Finale")
                    .put("veteranRosterScanLimit", 0)
                    .put("veteranRosterScanEvidence", false)
                    .put("veteranInspirationScanLimit", 0)
                    .put("veteranInspirationScanStartIndex", 0)
                    .toString()
            val module =
                StartModule(
                    object : com.facebook.react.bridge.BridgeReactContext(
                        object : android.content.ContextWrapper(null) {
                            override fun getApplicationContext(): android.content.Context = this
                        },
                    ) {
                        override fun getApplicationContext(): android.content.Context = this
                    },
                )
            try {
                DebugTestGate.cancel()
                DebugTestGate.finish()

                // A throw inside the launch body cancels the pending gate so the next Start succeeds.
                val firstToken = DebugTestGate.prepare(payload)
                val firstOk =
                    module.runGuardedStart(
                        launchId = firstToken,
                        checkReady = { true },
                        launch = { throw IllegalStateException("startup step failed") },
                    )
                assertEquals(false, firstOk)
                assertEquals(false, DebugTestGate.isPending())

                // A throw inside readyCheck also cancels the pending gate.
                val secondToken = DebugTestGate.prepare(payload)
                val secondOk =
                    module.runGuardedStart(
                        launchId = secondToken,
                        checkReady = { throw IllegalStateException("readyCheck failed") },
                        launch = { },
                    )
                assertEquals(false, secondOk)
                assertEquals(false, DebugTestGate.isPending())

                // A false readyCheck cancels the pending gate without throwing.
                val thirdToken = DebugTestGate.prepare(payload)
                val thirdOk =
                    module.runGuardedStart(
                        launchId = thirdToken,
                        checkReady = { false },
                        launch = { },
                    )
                assertEquals(false, thirdOk)
                assertEquals(false, DebugTestGate.isPending())

                // A healthy run keeps the gate pending for the overlay button to consume.
                val fourthToken = DebugTestGate.prepare(payload)
                var launched = false
                val fourthOk =
                    module.runGuardedStart(
                        launchId = fourthToken,
                        checkReady = { true },
                        launch = { launched = true },
                    )
                assertEquals(true, fourthOk)
                assertEquals(true, launched)
                assertEquals(true, DebugTestGate.isPending())
            } finally {
                DebugTestGate.cancel()
                DebugTestGate.finish()
            }
        }

        @Test
        fun `startProjectionWithCleanup unregisters EventBus and releases DebugTestGate when the prompt fails or throws`() {
            val payload =
                org.json.JSONObject()
                    .put("key", org.json.JSONObject.NULL)
                    .put("scenario", "URA Finale")
                    .put("veteranRosterScanLimit", 0)
                    .put("veteranRosterScanEvidence", false)
                    .put("veteranInspirationScanLimit", 0)
                    .put("veteranInspirationScanStartIndex", 0)
                    .toString()
            val module =
                StartModule(
                    object : com.facebook.react.bridge.BridgeReactContext(
                        object : android.content.ContextWrapper(null) {
                            override fun getApplicationContext(): android.content.Context = this
                        },
                    ) {
                        override fun getApplicationContext(): android.content.Context = this
                    },
                )
            try {
                val firstToken = DebugTestGate.prepare(payload)
                DebugTestGate.start(firstToken)
                var registered = 0
                var unregistered = 0
                val launched =
                    module.startProjectionWithCleanup(
                        registerBus = { registered++ },
                        unregisterBus = { unregistered++ },
                        launchPrompt = { false },
                        cancelGate = { DebugTestGate.cancel() },
                    )
                assertEquals(false, launched)
                assertEquals(1, registered)
                assertEquals(1, unregistered)
                assertEquals(false, DebugTestGate.isPending())

                // A subsequent Start can prepare cleanly instead of failing with "already pending".
                val secondToken = DebugTestGate.prepare(payload)
                DebugTestGate.start(secondToken)
                org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException::class.java) {
                    module.startProjectionWithCleanup(
                        registerBus = { registered++ },
                        unregisterBus = { unregistered++ },
                        launchPrompt = { throw IllegalStateException("prompt failed") },
                        cancelGate = { DebugTestGate.cancel() },
                    )
                }
                assertEquals(2, registered)
                assertEquals(2, unregistered)
                assertEquals(false, DebugTestGate.isPending())
                val thirdToken = DebugTestGate.prepare(payload)
                assertTrue(thirdToken.isNotBlank())
            } finally {
                DebugTestGate.cancel()
                DebugTestGate.finish()
            }
        }

        @Test
        fun `stopForLostCapture revokes a pending launch when capture stops before the overlay starts a session`() {
            val payload =
                org.json.JSONObject()
                    .put("key", org.json.JSONObject.NULL)
                    .put("scenario", "URA Finale")
                    .put("veteranRosterScanLimit", 0)
                    .put("veteranRosterScanEvidence", false)
                    .put("veteranInspirationScanLimit", 0)
                    .put("veteranInspirationScanStartIndex", 0)
                    .toString()
            try {
                DebugTestGate.cancel()
                DebugTestGate.finish()
                val token = DebugTestGate.prepare(payload)
                DebugTestGate.start(token)
                assertTrue(DebugTestGate.isPending())

                // Capture stopped from the notification before the overlay button started a session.
                StartModule.stopForLostCapture()
                assertEquals(false, DebugTestGate.isPending())

                // The next Start press must be able to prepare cleanly instead of seeing "already pending".
                val nextToken = DebugTestGate.prepare(payload)
                assertTrue(nextToken.isNotBlank())
            } finally {
                DebugTestGate.cancel()
                DebugTestGate.finish()
            }
        }
    }

    private fun uiDebugTestKeys(): Set<String> {
        val ui = repoFile("src/pages/DebugSettings/index.tsx").readText()
        val block =
            Regex("const debugTestKeys = \\[(.*?)] as const", RegexOption.DOT_MATCHES_ALL).find(ui)?.groupValues?.get(1)
                ?: error("could not find the debugTestKeys array in DebugSettings")
        return Regex("\"(debugMode_\\w+)\"").findAll(block).map { it.groupValues[1] }.toSet()
    }

    private fun repoFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val f = File(dir, relative)
            if (f.isFile) return f
            dir = dir?.parentFile
        }
        throw IllegalStateException("could not locate $relative from ${System.getProperty("user.dir")}")
    }
}
