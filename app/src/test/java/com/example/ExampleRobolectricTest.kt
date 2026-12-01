package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuraLocalDb
import com.example.data.local.ChannelScheduleEntity
import com.example.data.local.LocalJobQueueEntity
import com.example.data.local.ToolUpgradeHistoryEntity
import com.example.data.model.AgentRole
import com.example.data.model.UserCompanyProfile
import com.example.data.remote.ModelProviderClient
import com.example.core.CryptoVault
import com.example.media.AuraVideoEngine
import com.example.media.VoiceAndVideoEngine
import com.example.ui.AURA_20_SCREENS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import com.example.agents.AgencyAgentEngine
import com.example.agents.AgentOrchestrator
import com.example.agents.BuildEngineerAgent
import com.example.data.local.BuildRepairHistoryEntity
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.BackendSyncClient
import com.example.data.remote.GitHubClient
import com.example.data.remote.GitHubWorkflowRun
import com.example.data.remote.TrendResearchClient
import com.example.data.remote.YouTubeApiClient
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.core.ApkSelfUpdateManager
import com.example.core.BackupManager
import com.example.data.remote.GoogleDriveClient
import com.example.enterprise.EnterpriseOperationsEngine
import com.example.media.DriveToYouTubeFactory
import com.example.skills.AuraSkillOsEngine
import com.example.ui.AuthScreen
import com.example.ui.theme.AuraTheme
import com.google.firebase.firestore.FirebaseFirestore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app name matches AURA AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AURA AI", appName)
    }

    @Test
    fun `all 20 AI agent roles and 20 dashboard screens are uniquely registered`() {
        assertEquals(20, AgentRole.entries.size)
        AgentRole.entries.forEach { role ->
            assertTrue(role.displayName.isNotBlank())
            assertTrue(role.department.isNotBlank())
            assertTrue(role.summary.isNotBlank())
            assertEquals(role, AgentRole.fromRaw(role.name))
        }
        assertEquals(AgentRole.CEO_AGENT, AgentRole.fromRaw("UNKNOWN_ROLE"))

        assertEquals(24, AURA_20_SCREENS.size)
        val uniqueRoutes = AURA_20_SCREENS.map { it.route }.toSet()
        assertEquals(24, uniqueRoutes.size)
        assertTrue("github" in uniqueRoutes)
        assertTrue("skill_os" in uniqueRoutes)
        assertTrue("enterprise" in uniqueRoutes)
        assertTrue("drive_reels" in uniqueRoutes)
    }

    @Test
    fun `room v3 database seeds providers and agency agents catalog with 9 YouTube and 8 Dev specialists`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedDefaultProvidersIfNeeded(db)
            AuraLocalDb.seedAgencyAgentsFromAssets(context, db)
            val providers = db.providerConfigDao().observeAll().first()
            assertEquals(18, providers.size)
            assertTrue(providers.any { it.providerId == "gemini_direct" })
            assertTrue(providers.any { it.providerId == "groq" })
            assertTrue(providers.any { it.providerId == "moneyprinter_turbo" })
            assertTrue(providers.any { it.providerId == "qwen" })
            assertTrue(providers.any { it.providerId == "edge_tts" })
            assertTrue(providers.any { it.providerId == "pixabay" })

            val agents = db.agencyAgentDao().observeAll().first()
            assertEquals(268, agents.size)
            val ytTeam = agents.filter { it.teamTag == "YOUTUBE_SPECIALIST" }
            val devTeam = agents.filter { it.teamTag == "DEVELOPMENT" }
            assertEquals(9, ytTeam.size)
            assertEquals(8, devTeam.size)
            assertTrue(ytTeam.all { it.enabled && it.license == "MIT" && it.attribution.contains("msitarzewski/agency-agents") })
            assertTrue(devTeam.all { it.enabled && it.license == "MIT" })
            assertNotNull(db.agencyAgentDao().getById("product-trend-researcher"))
            assertNotNull(db.agencyAgentDao().getById("agents-orchestrator"))
            assertNotNull(db.agencyAgentDao().getById("testing-reality-checker"))

            val job = LocalJobQueueEntity(
                jobId = "job_test_01",
                workflowName = "Video Factory Test",
                channelId = "ch_test_01",
                currentStep = 4,
                totalSteps = 10,
                status = "RUNNING",
                idempotencyKey = "idem_test_01",
                checkpointJson = "{\"topic\":\"AI Systems\"}"
            )
            db.localJobQueueDao().upsert(job)
            val loaded = db.localJobQueueDao().findByIdempotencyKey("idem_test_01")
            assertNotNull(loaded)
            assertEquals(4, loaded?.currentStep)
            assertEquals("RUNNING", loaded?.status)
            assertNotNull(db.localJobQueueDao().getLatestRecoverableJob())

            // Multi-channel independent schedules
            db.channelScheduleDao().upsert(
                ChannelScheduleEntity("ch_ai", "AI Empire", enabled = true, videosPerDay = 2, maxDailyBudgetUsd = 8.0)
            )
            db.channelScheduleDao().upsert(
                ChannelScheduleEntity("ch_sci", "Science Lab", enabled = false, videosPerDay = 1, maxDailyBudgetUsd = 3.0)
            )
            val aiSched = db.channelScheduleDao().getByChannelId("ch_ai")
            val sciSched = db.channelScheduleDao().getByChannelId("ch_sci")
            assertTrue(aiSched?.enabled == true)
            assertFalse(sciSched?.enabled == true)
            assertEquals(8.0, aiSched?.maxDailyBudgetUsd ?: 0.0, 0.01)

            // Tool upgrade + rollback audit history
            db.toolUpgradeHistoryDao().insert(
                ToolUpgradeHistoryEntity(
                    upgradeId = "upg_01",
                    toolName = "Wan-AI/Wan2.2",
                    platform = "HUGGING_FACE",
                    previousStateJson = "{\"enabled\":false}",
                    newStateJson = "{\"enabled\":true}",
                    sandboxReport = "Apache-2.0 • Cloud adapter only",
                    status = "APPLIED"
                )
            )
            assertEquals(1, db.toolUpgradeHistoryDao().observeAll().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `agency engine enforces shared memory ACLs, tool permissions, version rollback, and markdown security`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedAgencyAgentsFromAssets(context, db)
            val vault = CryptoVault(context)
            val modelClient = ModelProviderClient(vault, db.providerConfigDao())
            val researchClient = TrendResearchClient()
            val ytClient = YouTubeApiClient(vault)
            val backendClient = BackendSyncClient(vault)
            val engine = AgencyAgentEngine(context, db, null, modelClient, researchClient, ytClient, backendClient, null)

            // 1. Shared memory ACL test: restricted key readable only by DEV, writable only by OWNER
            engine.writeSharedMemory(
                writerAgentId = "OWNER",
                key = "ci_signing_secret_note",
                namespace = "dev_ci",
                value = "Use Secrets panel only",
                readRolesCsv = "DEVELOPMENT",
                writeRolesCsv = "OWNER"
            )
            val devAgent = db.agencyAgentDao().getById("engineering-devops-automator")!!
            val ytAgent = db.agencyAgentDao().getById("marketing-tiktok-strategist")!!
            assertTrue(engine.readSharedMemory(devAgent, "ci_signing_secret_note").isSuccess)
            assertTrue(engine.readSharedMemory(ytAgent, "ci_signing_secret_note").isFailure)
            assertTrue(engine.writeSharedMemory(devAgent.agentId, "ci_signing_secret_note", "dev_ci", "tamper").isFailure)

            // 2. Tool permission enforcement
            assertTrue(engine.validateToolAndExecutionLimit(devAgent, "ci_workflow_inspect").isSuccess)
            assertTrue(engine.validateToolAndExecutionLimit(ytAgent, "ci_workflow_inspect").isFailure)

            // 3. Version update & rollback
            val updated = engine.updateAgentConfigAndVersion(
                agentId = devAgent.agentId,
                enabled = true,
                allowedToolsCsv = "ci_workflow_inspect",
                maxActionsPerRun = 3,
                maxDailyBudgetUsd = 1.5
            ).getOrThrow()
            assertEquals("1.0.1", updated.version)
            assertEquals(3, updated.maxActionsPerRun)
            val rolledBack = engine.rollbackAgentVersion(devAgent.agentId).getOrThrow()
            assertEquals("1.0.0", rolledBack.version)
            assertEquals(8, rolledBack.maxActionsPerRun)

            // 4. External markdown security evaluator
            val (safePass, _) = engine.evaluateMarkdownSecurity("# Clean MIT Agent\nUse Gemini REST API.", "MIT")
            assertTrue(safePass)
            val (blockedDcl, reportDcl) = engine.evaluateMarkdownSecurity("Load DexClassLoader('/tmp/x.dex')", "MIT")
            assertFalse(blockedDcl)
            assertTrue(reportDcl.contains("BLOCKED"))
            val (blockedLicense, _) = engine.evaluateMarkdownSecurity("# Clean Agent", "PROPRIETARY")
            assertFalse(blockedLicense)
        } finally {
            db.close()
        }
    }

    @Test
    fun `unified aura video engine isolates output directories per channel`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val engine = AuraVideoEngine(
                context = context,
                legacyEngine = VoiceAndVideoEngine(context),
                modelClient = ModelProviderClient(CryptoVault(context), db.providerConfigDao())
            )
            val dirA = engine.resolveChannelJobDir("channel_alpha", "job1")
            val dirB = engine.resolveChannelJobDir("channel_beta", "job1")
            assertNotEquals(dirA.absolutePath, dirB.absolutePath)
            assertTrue(dirA.exists() && dirB.exists())
        } finally {
            db.close()
        }
    }

    @Test
    fun `company profile defaults enforce safe publishing and budget guardrails`() {
        val defaults = UserCompanyProfile()
        assertFalse(defaults.automationEnabled)
        assertFalse(defaults.emergencyStopActive)
        assertEquals("APPROVAL_REQUIRED", defaults.publishingMode)
        assertTrue(defaults.dailyBudgetUsd > 0.0)
        assertTrue(defaults.dailyVideoLimit > 0)
    }

    @Test
    fun `module 19 github secret scanner, build engineer diagnosis, retry cap, and apk verification work reliably`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val vault = CryptoVault(context)
            val gh = GitHubClient(context, vault)
            val modelClient = ModelProviderClient(vault, db.providerConfigDao())
            val backendClient = BackendSyncClient(vault)
            val engineer = BuildEngineerAgent(db, null, gh, modelClient, backendClient)

            // 1. Secret scanner blocks credentials & clean workflows pass
            val cleanScan = gh.scanFilesForSecrets(gh.buildWorkflowSyncBundle())
            assertTrue(cleanScan.clean)
            val leakyScan = gh.scanFilesForSecrets(
                mapOf(
                    ".env" to "GEMINI_API_KEY=AIzaSy1234567890123456789012345",
                    "app/my-upload-key.jks" to "binary",
                    "Main.kt" to "val token = \"ghp_12345678901234567890123456\""
                )
            )
            assertFalse(leakyScan.clean)
            assertTrue(leakyScan.violations.size >= 3)

            // 2. Build Engineer classification & retry cap enforcement
            val (catKt, _) = engineer.classifyBuildLogError("e: file:///app/Main.kt:12:5 Unresolved reference: Foo")
            assertEquals("KOTLIN_COMPILE", catKt)
            val (catSign, _) = engineer.classifyBuildLogError("ERROR: Missing ANDROID_KEYSTORE_BASE64")
            assertEquals("SIGNING_ERROR", catSign)

            val fakeRun = GitHubWorkflowRun(
                runId = 9001L,
                runNumber = 42,
                name = "Build Android Debug APK",
                workflowPath = ".github/workflows/build-apk.yml",
                branch = "main",
                headSha = "abc1234567890",
                status = "completed",
                conclusion = "failure",
                htmlUrl = "https://github.com/owner/repo/actions/runs/9001",
                createdAt = "2026-11-29T10:00:00Z"
            )
            repeat(BuildEngineerAgent.MAX_AUTO_RETRIES) { i ->
                db.buildRepairHistoryDao().upsert(
                    BuildRepairHistoryEntity(
                        recordId = "r_$i",
                        repoFullName = "owner/repo",
                        workflowRunId = 9001L,
                        runNumber = 42,
                        branch = "main",
                        commitSha = "abc1234567890",
                        errorCategory = "KOTLIN_COMPILE",
                        diagnosis = "Retry #$i",
                        proposedFixSummary = "Patch",
                        repairAttemptCount = i + 1,
                        status = "RETRIED"
                    )
                )
            }
            val blockedRetry = engineer.retryBuildWithLimitGuard("owner/repo", fakeRun)
            assertTrue(blockedRetry.isFailure)
            assertTrue(blockedRetry.exceptionOrNull()?.message?.contains("limit") == true)

            // 3. APK structure & SHA-256 verification
            val rng = kotlin.random.Random(42)
            val sampleApk = File(context.cacheDir, "test_sample.apk")
            ZipOutputStream(FileOutputStream(sampleApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(rng.nextBytes(2048))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes.dex"))
                zos.write(rng.nextBytes(2048))
                zos.closeEntry()
            }
            val verified = gh.verifyLocalApkFile(sampleApk)
            assertTrue(verified.hasAndroidManifest && verified.hasDexClasses)
            assertEquals(64, verified.sha256.length)
            assertTrue(verified.sizeBytes >= 1024L)
            val mismatchFailure = runCatching {
                gh.verifyLocalApkFile(sampleApk, expectedSha256 = "0".repeat(64))
            }
            assertTrue(mismatchFailure.isFailure)
            sampleApk.delete()
        } finally {
            db.close()
        }
    }

    @Test
    fun `modules 26-45 skill os seeds 19 categories and enforces test gate, upgrade rollback, workflows, knowledge ACLs, and telemetry`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedSkillOsCatalogIfNeeded(db)
            AuraLocalDb.seedAgencyAgentsFromAssets(context, db)
            val skills = db.skillDao().getAllOnce()
            assertEquals(19, AuraSkillOsEngine.SKILL_CATEGORIES.size)
            assertTrue(skills.size >= 18)

            val vault = CryptoVault(context)
            val engine = AuraSkillOsEngine(
                context = context,
                localDb = db,
                firestore = null,
                modelClient = ModelProviderClient(vault, db.providerConfigDao()),
                researchClient = TrendResearchClient(),
                gitHubClient = GitHubClient(context, vault),
                backendClient = BackendSyncClient(vault)
            )

            // 1. Security & test gate blocks unsafe and failing skills from registration
            val blockedDcl = engine.createAndTestSkill(
                skillId = "bad_dcl",
                name = "Unsafe Loader",
                category = "Cybersecurity",
                description = "Should fail security",
                implementationCode = "fun load() { DexClassLoader(\"a.dex\") }",
                unitTestsCode = "assertTrue(true)"
            )
            assertTrue(blockedDcl.isFailure)
            assertEquals(null, db.skillDao().getById("bad_dcl"))

            val failingUnit = engine.createAndTestSkill(
                skillId = "bad_unit",
                name = "Failing Skill",
                category = "Business",
                description = "Should fail tests",
                implementationCode = "fun runTask(): Int = 1",
                unitTestsCode = "FORCE_FAIL"
            )
            assertTrue(failingUnit.isFailure)
            assertEquals(null, db.skillDao().getById("bad_unit"))

            // 2. Valid skill creation -> install -> upgrade -> rollback
            val created = engine.createAndTestSkill(
                skillId = "skill_roi_kt",
                name = "ROI Helper",
                category = "Business",
                description = "Calculates ROI",
                implementationCode = "fun calcRoi(r: Double): Double = r * 2",
                unitTestsCode = "assertEquals(20.0, calcRoi(10.0))",
                assignedAgentIdsCsv = "analytics-reporter",
                autoInstall = true
            ).getOrThrow()
            assertTrue(created.installed && created.enabled && created.testPassed)

            val upgraded = engine.upgradeSkill("skill_roi_kt", newDescription = "Calculates ROI v2").getOrThrow()
            assertEquals("1.0.1", upgraded.version)
            val rolledBack = engine.rollbackSkill("skill_roi_kt").getOrThrow()
            assertEquals("1.0.0", rolledBack.version)

            // 3. Autonomous Workflow pause for human approval & resume completion
            val wf = engine.composeWorkflowFromGoal(
                name = "Translation & Data QA",
                objectivePrompt = "Translate titles to urdu and compute data warehouse summary",
                mode = "SEQUENTIAL",
                requiresHumanApproval = true
            )
            val paused = engine.executeWorkflow(wf.workflowId, resumeFromCheckpoint = true, humanApproved = false).getOrThrow()
            assertEquals("PAUSED_APPROVAL", paused.status)
            val completed = engine.executeWorkflow(wf.workflowId, resumeFromCheckpoint = true, humanApproved = true).getOrThrow()
            assertEquals("COMPLETED", completed.status)

            // 4. Knowledge graph ACL & Multilingual glossary & Live telemetry
            engine.upsertKnowledgeNode(
                title = "Confidential Growth Secret",
                category = "BUSINESS_KNOWLEDGE",
                content = "Sponsor floor is 3000 USD",
                allowedRolesCsv = "OWNER,analytics-reporter"
            )
            assertTrue(engine.searchKnowledge("analytics-reporter", "Sponsor").isNotEmpty())
            assertTrue(engine.searchKnowledge("guest-user", "Sponsor").isEmpty())

            val urEntry = engine.addGlossaryEntry("Subscribe", "ur", "سبسکرائب", "subscribe")
            assertTrue(urEntry.rtlRequired)

            val telemetry = engine.collectLiveResourceTelemetry(dailyBudgetUsd = 10.0, spentTodayUsd = 1.0)
            assertTrue(telemetry.ramTotalMb > 0L)
            assertTrue(telemetry.storageFreeMb >= 0L)

            val bench = engine.runAgentBenchmarkAndLearn("engineering-ai-engineer", "Compile SEO matrix", simulateMissingSkill = true).getOrThrow()
            assertTrue(bench.afterScore > bench.beforeScore)
            assertTrue(bench.passed)
        } finally {
            db.close()
        }
    }

    @Test
    fun `modules 46-58 enterprise gate, vault rotation, apk verification, pdf flate extraction, and drive reels copyright gate`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedEnterpriseV6CatalogIfNeeded(db)
            val schedules = db.globalScheduleDao().getEnabledOnce()
            assertTrue(schedules.size >= 6)
            assertEquals("HIGH", schedules.first().priority)

            val vault = CryptoVault(context)
            // Redaction check (M49)
            val redacted = CryptoVault.redactSecretsForLogs("Auth Bearer secret_token_12345678 and AIzaSy1234567890123456789012345")
            assertFalse(redacted.contains("secret_token_12345678"))
            assertFalse(redacted.contains("AIzaSy1234567890123456789012345"))

            // PDF FlateDecode + /URI extraction (M58)
            val driveClient = GoogleDriveClient(vault)
            val compressedStream = ByteArrayOutputStream().use { baos ->
                DeflaterOutputStream(baos).use { def ->
                    def.write("Check /URI (https://drive.google.com/file/d/1ZxYvWuTsRqPoNmLk/view) now".toByteArray())
                }
                baos.toByteArray()
            }
            val syntheticPdf = "%PDF-1.4\n1 0 obj\n<< /Filter /FlateDecode >>\nstream\n".toByteArray() +
                compressedStream +
                "\nendstream\nendobj\n".toByteArray()
            val extracted = driveClient.extractLinksFromPdfBytes(syntheticPdf)
            assertTrue(extracted.any { it.contains("1ZxYvWuTsRqPoNmLk") })

            // 12-Category detection + non-cropped center-fit + copyright upload gate (M58)
            val modelClient = ModelProviderClient(vault, db.providerConfigDao())
            val ytClient = YouTubeApiClient(vault)
            val videoEngine = AuraVideoEngine(context, VoiceAndVideoEngine(context), modelClient)
            val factory = DriveToYouTubeFactory(context, db, null, driveClient, modelClient, ytClient, videoEngine)
            assertEquals("Cricket Reels", factory.detectCategory("babar_azam_psl_six.mp4"))
            assertEquals("Islamic and Quran Reminders", factory.detectCategory("ramadan_quran_reminder.mov"))
            assertEquals("Chef Reels", factory.detectCategory("chicken_biryani_recipe.mp4"))

            val queued = factory.discoverAndQueueDriveFiles(
                listOf(
                    com.example.data.remote.DriveFileItem(
                        id = "drv_file_01",
                        name = "tiktok_watermark_cooking.mp4",
                        mimeType = "video/mp4",
                        sizeBytes = 2048L,
                        md5Checksum = "",
                        modifiedTime = "",
                        webViewLink = "https://drive.google.com/file/d/drv_file_01/view"
                    )
                ),
                emptyList()
            ).first()
            assertTrue(queued.copyrightRiskFlag)
            val blockedPublish = factory.publishEditedReelToYouTube(queued, "private", null)
            assertTrue(blockedPublish.isFailure)

            // Enterprise Gate: Business financial approval & Production Acceptance Gate (M56 & Gate)
            val apkMgr = ApkSelfUpdateManager(context, db)
            val enterprise = EnterpriseOperationsEngine(
                context = context,
                localDb = db,
                firestore = null,
                vault = vault,
                modelClient = modelClient,
                backendClient = BackendSyncClient(vault),
                apkSelfUpdateManager = apkMgr,
                driveClient = driveClient,
                backupManager = BackupManager(context, db)
            )
            val finOp = enterprise.createBusinessOpportunity("SAAS", "Paid Ad Test", "Sponsor test", 300.0, 40.0, true)
            assertTrue(enterprise.executeBusinessOperation(finOp.itemId, ownerExplicitlyApproved = false).isFailure)
            assertTrue(enterprise.executeBusinessOperation(finOp.itemId, ownerExplicitlyApproved = true).isSuccess)

            // Final Production Acceptance Gate must refuse ACTIVE if testStatus == PENDING
            val pendingGate = enterprise.setFeatureAcceptanceStatus("cloud_brain", "ACTIVE", "PENDING")
            assertTrue(pendingGate.isFailure)
            val passedGate = enterprise.setFeatureAcceptanceStatus("cloud_brain", "ACTIVE", "PASSED")
            assertTrue(passedGate.isSuccess)
        } finally {
            db.close()
        }
    }

    @Test
    fun `firebase init, app check debug token, and web client id lookup work without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val initialized = AuraApplication.safeInitializeFirebaseAppOnly(context)
        if (initialized) {
            assertTrue(AuraApplication.isFirebaseConfigured(context))

            val tokenIntent = android.content.Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "test-debug-secret-123")
            assertTrue(AuraApplication.safeInitializeFirebase(context, tokenIntent))

            val snap = com.example.core.FirebaseDiagnostics.refresh(context)
            assertEquals("com.aistudio.auraai.ytkmpq", snap.packageName)
            assertTrue(snap.firebaseAppInitialized)
            assertTrue(snap.webClientIdConfigured)
            assertTrue(snap.firestoreReady)
            assertTrue(snap.appCheckConfigured)
            assertEquals("DEBUG_PROVIDER", snap.appCheckMode)
            assertTrue(snap.firebaseAiReady)

            // Verify App Check debug secret was persisted synchronously for FirebaseApp instance
            val persistenceKey = com.google.firebase.FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences("com.google.firebase.appcheck.debug.store.$persistenceKey", Context.MODE_PRIVATE)
            assertEquals("test-debug-secret-123", prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
        } else {
            // When google-services.json is absent or unconfigured, verify safe graceful fallback to local/guest mode without crashing
            assertFalse(AuraApplication.isFirebaseConfigured(context))
            val tokenIntent = android.content.Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "test-debug-secret-123")
            assertFalse(AuraApplication.safeInitializeFirebase(context, tokenIntent))
            val snap = com.example.core.FirebaseDiagnostics.refresh(context)
            assertFalse(snap.firebaseAppInitialized)
            assertFalse(snap.firestoreReady)
            assertFalse(snap.firebaseAiReady)
            assertEquals("DISCONNECTED", snap.firebaseProbeStatus)
        }
    }

    @Test
    fun `auth error mapping and guest mode warning work cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cancelMsg = com.example.core.FirebaseDiagnostics.mapAuthErrorMessage(
            context,
            androidx.credentials.exceptions.GetCredentialCancellationException("User cancelled")
        )
        assertTrue(cancelMsg.contains("cancelled", ignoreCase = true))

        val noCredMsg = com.example.core.FirebaseDiagnostics.mapAuthErrorMessage(
            context,
            androidx.credentials.exceptions.NoCredentialException("No credentials")
        )
        assertTrue(noCredMsg.contains("SHA-1") && noCredMsg.contains("com.aistudio.auraai.ytkmpq"))

        val devErrMsg = com.example.core.FirebaseDiagnostics.mapAuthErrorMessage(
            context,
            IllegalStateException("10: DEVELOPER_ERROR")
        )
        assertTrue(devErrMsg.contains("DEVELOPER_ERROR"))
    }

    @Test
    fun `network security policy permits local ollama and blocks cleartext remote hosts`() {
        assertTrue(com.example.core.AuraNetworkSecurity.validateEndpointUrl("http://127.0.0.1:11434", allowLocalHttp = true).isSuccess)
        assertTrue(com.example.core.AuraNetworkSecurity.validateEndpointUrl("http://10.0.2.2:11434", allowLocalHttp = true).isSuccess)
        assertTrue(com.example.core.AuraNetworkSecurity.validateEndpointUrl("http://192.168.1.42:11434", allowLocalHttp = true).isSuccess)
        assertTrue(com.example.core.AuraNetworkSecurity.validateEndpointUrl("https://ollama.mydomain.com", allowLocalHttp = true).isSuccess)

        val blockedRemoteHttp = com.example.core.AuraNetworkSecurity.validateEndpointUrl("http://api.external-host.com/v1", allowLocalHttp = true)
        assertTrue(blockedRemoteHttp.isFailure)
        assertTrue(blockedRemoteHttp.exceptionOrNull()?.message?.contains("HTTPS", ignoreCase = true) == true)
    }

    @Test
    fun `ollama connectivity tests verify tags and chat and refuse faking empty models`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        var returnEmptyModels = false
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tags") { exchange ->
            val json = if (returnEmptyModels) {
                """{"models":[]}"""
            } else {
                """{"models":[{"name":"qwen2.5:7b"},{"name":"llama3.2:latest"}]}"""
            }
            val bytes = json.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/api/chat") { exchange ->
            val bytes = """{"message":{"role":"assistant","content":"OK"}}""".toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            AuraLocalDb.seedDefaultProvidersIfNeeded(db)
            val port = server.address.port
            db.providerConfigDao().updateSettings("ollama_local", "nonexistent-model", true, "http://127.0.0.1:$port", System.currentTimeMillis())
            val vault = CryptoVault(context)
            val client = ModelProviderClient(vault, db.providerConfigDao(), context, retryBaseDelayMs = 0L)

            val provider = db.providerConfigDao().getById("ollama_local")!!
            val passRes = client.testProviderConnection(provider)
            assertEquals("LOCAL_READY", passRes.status)
            assertTrue(passRes.discoveredModels.contains("qwen2.5:7b"))

            // Updated provider should auto-select discovered qwen2.5:7b and succeed chat inference
            val updatedProvider = db.providerConfigDao().getById("ollama_local")!!
            assertEquals("qwen2.5:7b", updatedProvider.defaultModel)
            val chatRes = client.callOllama(updatedProvider, "Say OK")
            assertTrue(chatRes.isSuccess)
            assertEquals("OK", chatRes.getOrThrow().text)

            // Empty models list must NOT pretend LOCAL_READY
            returnEmptyModels = true
            val emptyRes = client.testProviderConnection(updatedProvider)
            assertEquals("ERROR", emptyRes.status)
            assertTrue(emptyRes.message.contains("0 models"))
        } finally {
            server.stop(0)
            db.close()
        }
    }

    @Test
    fun `gemini direct api retries transient 503 and enforces honest failure when unauthenticated`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedDefaultProvidersIfNeeded(db)
            val vault = CryptoVault(context)
            var generateAttempts = 0
            val fakeTransport = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    assertEquals("test-gemini-vault-key", req.header("x-goog-api-key"))
                    val (code, body) = when {
                        url.endsWith("/models") -> 200 to """{"models":[{"name":"models/gemini-2.5-flash"}]}"""
                        url.contains(":generateContent") -> {
                            generateAttempts++
                            if (generateAttempts == 1) {
                                503 to """{"error":{"message":"Transient overload"}}"""
                            } else {
                                200 to """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}"""
                            }
                        }
                        else -> 404 to "{}"
                    }
                    okhttp3.Response.Builder()
                        .request(req)
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(code)
                        .message(if (code == 200) "OK" else "ERR")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()

            val client = ModelProviderClient(vault, db.providerConfigDao(), context, retryBaseDelayMs = 0L, customHttpClient = fakeTransport)
            val geminiDirect = db.providerConfigDao().getById("gemini_direct")!!

            // Without vault key -> UNCHECKED (never faked as CONNECTED)
            vault.deleteSecret("gemini_direct")
            val missingKey = client.testProviderConnection(geminiDirect)
            assertEquals("UNCHECKED", missingKey.status)

            // With vault key -> lists models, hits transient 503 once, retries, succeeds on attempt 2
            vault.putSecret("gemini_direct", "test-gemini-vault-key")
            val connected = client.testProviderConnection(geminiDirect)
            assertEquals("CONNECTED", connected.status)
            assertEquals(2, generateAttempts)
            assertTrue(connected.discoveredModels.contains("gemini-2.5-flash"))
        } finally {
            db.close()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h915dp")
    fun `auth screen renders startup diagnostics, google sign in button, and guest mode cloud warning`() {
        var enteredGuest = false
        composeRule.setContent {
            AuraTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueWithoutSignIn = { enteredGuest = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Startup Diagnostics", substring = true)
            .assertExists()
        composeRule.onNodeWithText("Cloud Warning:", substring = true)
            .assertExists()
        composeRule.onNodeWithTag("google_sign_in_button")
            .assertExists()
        composeRule.onNodeWithTag("skip_sign_in_button")
            .assertExists()
            .performClick()
        assertTrue(enteredGuest)
    }

    @Test
    fun `diagnostics report unverified or disconnected before real probes run`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snap = com.example.core.FirebaseDiagnostics.refresh(context)
        assertFalse(snap.firebaseConnected)
        assertFalse(snap.geminiConnected)
        assertFalse(snap.ollamaConnected)
        val expectedFbStatus = if (snap.firebaseAppInitialized) "UNVERIFIED" else "DISCONNECTED"
        assertEquals(expectedFbStatus, snap.firebaseProbeStatus)
        assertEquals("UNVERIFIED", snap.geminiProbeStatus)
        assertEquals("UNVERIFIED", snap.ollamaProbeStatus)
        assertTrue(snap.apkSha1.isNotBlank() || snap.packageName == "com.aistudio.auraai.ytkmpq")
    }

    @Test
    fun `guest local studio store persists settings, chat history, and channels while strict repo enforces sign in`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val localStore = com.example.core.LocalStudioStore(context)
        val guestRepo = AuraFirestoreRepository(db = null, auth = null, localStudioStore = localStore)

        guestRepo.updateCompanySettings(companyName = "AURA Offline Lab", dailyBudgetUsd = 25.0, publishingMode = "DRAFT_ONLY").getOrThrow()
        guestRepo.postAgentMessage("OWNER", "CEO_AGENT", "aura_main", "Run local audit", "CHAT").getOrThrow()
        val profile = guestRepo.observeCompanyProfile().first()
        val msgs = guestRepo.observeAgentMessages().first()
        assertEquals("AURA Offline Lab", profile?.companyName)
        assertEquals(25.0, profile?.dailyBudgetUsd ?: 0.0, 0.01)
        assertTrue(msgs.any { it.content == "Run local audit" })

        // Strict repository (without LocalStudioStore) must still block writes when signed out
        val strictRepo = AuraFirestoreRepository(db = null, auth = null, localStudioStore = null)
        val strictWrite = strictRepo.updateCompanySettings(companyName = "ShouldFail")
        assertTrue(strictWrite.isFailure)
    }

    @Test
    fun `groq provider and gemini direct json fallback execute cleanly without firebase ai`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuraLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AuraLocalDb.seedDefaultProvidersIfNeeded(db)
            db.providerConfigDao().updateSettings("firebase_gemini", "gemini-3.8-flash", false, "", 0L)
            db.providerConfigDao().updateSettings("gemini_direct", "gemini-2.5-flash", true, "https://generativelanguage.googleapis.com/v1beta", 0L)
            val vault = CryptoVault(context)
            vault.putSecret("groq", "gsk_test_groq_key")
            vault.putSecret("gemini_direct", "AIza_test_gemini_key")

            var sawJsonMime = false
            val fakeTransport = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    val bodyStr = okio.Buffer().also { req.body?.writeTo(it) }.readUtf8()
                    if (url.contains("generativelanguage.googleapis.com") &&
                        bodyStr.contains("responseMimeType") &&
                        bodyStr.contains("json")
                    ) {
                        sawJsonMime = true
                    }
                    val respBody = when {
                        url.contains("api.groq.com") ->
                            """{"choices":[{"message":{"content":"GROQ_OK"}}],"usage":{"total_tokens":12}}"""
                        url.contains("generativelanguage.googleapis.com") ->
                            """{"candidates":[{"content":{"parts":[{"text":"{\"ok\":true}"}]}}]}"""
                        else -> "{}"
                    }
                    okhttp3.Response.Builder()
                        .request(req)
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(respBody.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()

            val client = ModelProviderClient(vault, db.providerConfigDao(), context, retryBaseDelayMs = 0L, customHttpClient = fakeTransport)
            val groqProvider = db.providerConfigDao().getById("groq")!!
            val groqTest = client.testProviderConnection(groqProvider)
            assertEquals("CONNECTED", groqTest.status)

            // Fallback via generateText(jsonSchema != null) should fall back to gemini_direct when Firebase AI fails
            val fallback = client.generateText(
                prompt = "Return JSON",
                jsonSchema = com.google.firebase.ai.type.Schema.obj(
                    mapOf("ok" to com.google.firebase.ai.type.Schema.boolean())
                )
            )
            assertTrue(fallback.isSuccess)
            assertEquals("gemini_direct", fallback.getOrThrow().providerId)
            assertTrue(sawJsonMime)
        } finally {
            db.close()
        }
    }

    @Test
    fun `automation settings, feature requests, tool installations, and update history persist cleanly and enforce auth`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val localStore = com.example.core.LocalStudioStore(context)
        val guestRepo = AuraFirestoreRepository(db = null, auth = null, localStudioStore = localStore)

        guestRepo.saveAutomationSetting(
            com.example.data.model.AutomationSettingRecord(
                id = "drive_monitor",
                settingKey = "drive_monitor",
                scope = "DRIVE",
                enabled = true,
                publishingMode = "APPROVAL_REQUIRED",
                dailyVideoLimit = 4,
                dailyBudgetUsd = 20.0,
                monitoredFolderId = "folder_123",
                monitoredFolderName = "Reels Inbox"
            )
        ).getOrThrow()
        guestRepo.saveFeatureRequest(
            com.example.data.model.FeatureRequestRecord(
                id = "req_urdu_subs",
                featureKey = "req_urdu_subs",
                title = "Urdu Subtitle Burner",
                description = "Auto align Nastaliq captions",
                category = "MEDIA",
                priority = "HIGH",
                status = "REQUESTED",
                testStatus = "PENDING"
            )
        ).getOrThrow()
        guestRepo.saveToolInstallation(
            com.example.data.model.ToolInstallationRecord(
                id = "skill_trend_rss",
                toolId = "skill_trend_rss",
                toolName = "Trend RSS Scout",
                sourcePlatform = "BUILT_IN",
                version = "1.0.1",
                category = "Research",
                installStatus = "UPGRADED",
                securityStatus = "VERIFIED",
                rollbackVersion = "1.0.0"
            )
        ).getOrThrow()
        guestRepo.saveUpdateHistory(
            com.example.data.model.UpdateHistoryRecord(
                id = "upd_ci_10",
                updateId = "upd_ci_10",
                packageId = "com.aistudio.auraai.ytkmpq",
                versionTag = "1.0.2",
                versionCode = 3,
                apkSha256 = "deadbeef1234",
                signatureMatched = true,
                status = "VERIFIED"
            )
        ).getOrThrow()

        val settings = guestRepo.observeAutomationSettings().first()
        val requests = guestRepo.observeFeatureRequests().first()
        val installs = guestRepo.observeToolInstallations().first()
        val updates = guestRepo.observeUpdateHistory().first()

        assertTrue(settings.any { it.settingKey == "drive_monitor" && it.monitoredFolderId == "folder_123" })
        assertTrue(requests.any { it.featureKey == "req_urdu_subs" && it.priority == "HIGH" })
        assertTrue(installs.any { it.toolId == "skill_trend_rss" && it.installStatus == "UPGRADED" })
        assertTrue(updates.any { it.updateId == "upd_ci_10" && it.signatureMatched })

        val strictRepo = AuraFirestoreRepository(db = null, auth = null, localStudioStore = null)
        assertTrue(strictRepo.saveAutomationSetting(com.example.data.model.AutomationSettingRecord(settingKey = "x")).isFailure)
        assertTrue(strictRepo.saveFeatureRequest(com.example.data.model.FeatureRequestRecord(featureKey = "x", title = "T")).isFailure)
        assertTrue(strictRepo.saveToolInstallation(com.example.data.model.ToolInstallationRecord(toolId = "x", toolName = "N")).isFailure)
        assertTrue(strictRepo.saveUpdateHistory(com.example.data.model.UpdateHistoryRecord(updateId = "x", packageId = "p", versionTag = "1.0")).isFailure)
        assertTrue(strictRepo.verifyAuthenticatedRoundTripProbe().isFailure)
    }
}


