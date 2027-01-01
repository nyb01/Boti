package com.example

import com.example.data.AgentDraft
import com.example.data.AgentLifecycleState
import com.example.data.AgentTask
import com.example.data.AgentThinkingLevel
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.AutonomousAgent
import com.example.data.BotGeneratorEngine
import com.example.data.BotMessageValidator
import com.example.data.PlatformPermission
import com.example.data.PlatformRole
import com.example.data.RbacPolicy
import com.example.data.RiskLevel
import com.example.data.estimateTokens
import com.example.security.CryptoKeystoreHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotiCoreTest {

    @Test
    fun lifecycle_allowsValidTransitions_andBlocksShortcuts() {
        assertFalse(AgentLifecycleState.CREATED.canTransitionTo(AgentLifecycleState.READY))
        assertFalse(AgentLifecycleState.CREATED.canTransitionTo(AgentLifecycleState.RUNNING))
        assertTrue(AgentLifecycleState.CREATED.canTransitionTo(AgentLifecycleState.CONFIGURED))
        assertTrue(AgentLifecycleState.CONFIGURED.canTransitionTo(AgentLifecycleState.VALIDATING))
        assertTrue(AgentLifecycleState.VALIDATING.canTransitionTo(AgentLifecycleState.READY))
        assertTrue(AgentLifecycleState.READY.canTransitionTo(AgentLifecycleState.STARTING))
        assertTrue(AgentLifecycleState.STARTING.canTransitionTo(AgentLifecycleState.RUNNING))
        assertTrue(AgentLifecycleState.RUNNING.canTransitionTo(AgentLifecycleState.IDLE))
        assertTrue(AgentLifecycleState.RUNNING.canTransitionTo(AgentLifecycleState.FAILED))
        assertTrue(AgentLifecycleState.FAILED.canTransitionTo(AgentLifecycleState.RECOVERING))
        assertTrue(AgentLifecycleState.RECOVERING.canTransitionTo(AgentLifecycleState.RUNNING))

        // Terminal state cannot resurrect
        assertTrue(AgentLifecycleState.TERMINATED.allowedNextStates().isEmpty())
        assertFalse(AgentLifecycleState.TERMINATED.canTransitionTo(AgentLifecycleState.READY))
        assertFalse(AgentLifecycleState.TERMINATED.canTransitionTo(AgentLifecycleState.RUNNING))
    }

    @Test
    fun agentDraft_rejectsMinimalThinkingForHydrogenAndFlash() {
        val invalidHydrogen = AgentDraft(
            name = "Planner Bot",
            systemPrompt = "Decompose user goals cleanly and return JSON.",
            primaryModel = "gemini-4-hydrogen",
            thinkingLevel = AgentThinkingLevel.MINIMAL
        )
        val report = invalidHydrogen.validate()
        assertFalse(report.isValid)
        assertTrue(report.issues.any { it.contains("gemini-4-hydrogen") })

        val validHydrogen = invalidHydrogen.copy(thinkingLevel = AgentThinkingLevel.LOW)
        assertTrue(validHydrogen.validate().isValid)
        assertEquals(6, validHydrogen.validate().checksPassed)

        val highRiskDraft = validHydrogen.copy(allowedTools = listOf("MEMORY_READ", "EXTERNAL_WEBHOOK"))
        assertEquals(RiskLevel.HIGH, highRiskDraft.computedRiskLevel())
    }

    @Test
    fun messageValidator_blocksSelfLoop_disabledComms_oversize_andDuplicates() {
        val agentA = AutonomousAgent(id = "agent_a", allowBotToBotComms = true)
        val agentB = AutonomousAgent(id = "agent_b", allowBotToBotComms = true)
        val agentClosed = AutonomousAgent(id = "agent_c", allowBotToBotComms = false)

        // Self-messaging blocked
        assertTrue(BotMessageValidator.validate(agentA, agentA, "ping").isFailure)
        // Disabled comms blocked
        assertTrue(BotMessageValidator.validate(agentA, agentClosed, "ping").isFailure)
        // Blank payload blocked
        assertTrue(BotMessageValidator.validate(agentA, agentB, "   ").isFailure)
        // Oversize payload blocked
        val tooLong = "x".repeat(BotMessageValidator.MAX_PAYLOAD_LENGTH + 1)
        assertTrue(BotMessageValidator.validate(agentA, agentB, tooLong).isFailure)
        // Duplicate idempotency key blocked
        assertTrue(
            BotMessageValidator.validate(
                agentA,
                agentB,
                "delegate task",
                existingIdempotencyKeys = setOf("idem_dup"),
                idempotencyKey = "idem_dup"
            ).isFailure
        )
        // Valid message allowed
        assertEquals(
            "idem_ok",
            BotMessageValidator.validate(
                agentA,
                agentB,
                "summarize support queue",
                idempotencyKey = "idem_ok"
            ).getOrNull()
        )
    }

    @Test
    fun rbacPolicy_enforcesLeastPrivilegeBoundaries() {
        assertEquals(PlatformRole.USER, PlatformRole.fromClaim(null))
        assertEquals(PlatformRole.USER, PlatformRole.fromClaim("UNKNOWN_ROLE"))
        assertEquals(PlatformRole.ADMIN, PlatformRole.fromClaim("admin"))

        assertTrue(RbacPolicy.hasPermission(PlatformRole.USER, PlatformPermission.MANAGE_OWN_AGENTS))
        assertFalse(RbacPolicy.hasPermission(PlatformRole.USER, PlatformPermission.MANAGE_USERS))
        assertFalse(RbacPolicy.hasPermission(PlatformRole.USER, PlatformPermission.MANAGE_PLATFORM_CONFIG))
        assertFalse(RbacPolicy.hasPermission(PlatformRole.DEVELOPER, PlatformPermission.MANAGE_USERS))
        assertTrue(RbacPolicy.hasPermission(PlatformRole.ADMIN, PlatformPermission.MANAGE_USERS))
        assertTrue(RbacPolicy.hasPermission(PlatformRole.SUPER_ADMIN, PlatformPermission.MANAGE_PLATFORM_CONFIG))
    }

    @Test
    fun telemetrySeries_usesOnlyRealMeasuredClientAiTasks() {
        val fakeTask = AgentTask(id = "t1", measuredLatencyMs = 999L, measurementSource = "SIMULATED")
        val zeroTask = AgentTask(id = "t2", measuredLatencyMs = 0L, measurementSource = "MEASURED_CLIENT_AI")
        val realTask1 = AgentTask(id = "t3", measuredLatencyMs = 420L, measurementSource = "MEASURED_CLIENT_AI")
        val realTask2 = AgentTask(id = "t4", measuredLatencyMs = 680L, measurementSource = "MEASURED_CLIENT_AI")

        assertTrue(BotGeneratorEngine.buildMeasuredLatencySeries(emptyList()).isEmpty())
        assertTrue(BotGeneratorEngine.buildMeasuredLatencySeries(listOf(fakeTask, zeroTask)).isEmpty())
        assertEquals(
            listOf(420f, 680f),
            BotGeneratorEngine.buildMeasuredLatencySeries(listOf(fakeTask, zeroTask, realTask1, realTask2))
        )
    }

    @Test
    fun helpers_maskSecrets_estimateTokens_andLocalizeStrings() {
        assertEquals("", CryptoKeystoreHelper.maskSecret("   "))
        assertEquals("••••", CryptoKeystoreHelper.maskSecret("12345"))
        assertEquals("••••••••7890", CryptoKeystoreHelper.maskSecret("sk-test-1234567890"))
        assertTrue(estimateTokens("hello world") >= 1)
        assertEquals("Boti", AppStrings.appTitle(AppLanguage.AR))
        assertEquals("Control Center", AppStrings.overviewTitle(AppLanguage.EN))
        assertEquals("مركز التحكم", AppStrings.overviewTitle(AppLanguage.AR))
    }
}
