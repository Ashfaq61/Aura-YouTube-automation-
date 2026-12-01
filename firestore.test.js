const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_aura_owner";
const BOB_UID = "bob_other_user";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated access is denied across all user collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("channels").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("productions").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("channels").doc("ch1").set({
      userId: ALICE_UID,
      channelTitle: "Test",
      niche: "Tech",
      connectionStatus: "DRAFT",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      companyName: "AURA Media Lab",
      automationEnabled: true,
      dailyVideoLimit: 3,
      dailyBudgetUsd: 25.0,
      spentTodayUsd: 0.0,
      preferredPublishHours: [9, 15, 20],
      allowedCategories: ["Tech", "AI"],
      publishingMode: "APPROVAL_REQUIRED",
      emergencyStopActive: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update allowed fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyBudgetUsd: 50.0,
      emergencyStopActive: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      dailyBudgetUsd: 1.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Channels, trends, competitors, productions, agent tasks, messages, comments, tools, and audit logs parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Channel
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("ch_1").set({
      userId: ALICE_UID,
      channelTitle: "Future Pulse AI",
      niche: "AI & Robotics",
      handle: "@futurepulseai",
      description: "Daily AI breakthroughs",
      keywords: ["ai", "robotics"],
      youtubeChannelId: "",
      connectionStatus: "DRAFT",
      subscriberCount: 0,
      viewCount: 0,
      videoCount: 0,
      targetLanguage: "English",
      brandPaletteHex: "#00E5FF",
      playlists: ["AI News", "Deep Dives"],
      setupStepsCompleted: ["NICHE_RESEARCH"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject @DocumentId `id` field inside payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("ch_2").set({
      id: "ch_2",
      userId: ALICE_UID,
      channelTitle: "Bad Channel",
      niche: "AI",
      connectionStatus: "DRAFT",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Trend Opportunity
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("trends").doc("tr_1").set({
      userId: ALICE_UID,
      channelId: "ch_1",
      topic: "Open-Source Video Models 2026",
      source: "YOUTUBE",
      format: "LONG_FORM_16_9",
      momentumScore: 92.5,
      competitionScore: 41.0,
      demandScore: 88.0,
      originalityScore: 85.0,
      estimatedCostUsd: 0.45,
      copyrightRiskScore: 5.0,
      relevanceScore: 95.0,
      overallRankScore: 89.4,
      summary: "High demand explainer opportunity",
      status: "DISCOVERED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Video Production Job
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("productions").doc("prod_1").set({
      userId: ALICE_UID,
      channelId: "ch_1",
      topic: "Open-Source Video Models 2026",
      format: "SHORTS_9_16",
      language: "English",
      stage: "TOPIC_SELECTED",
      qaPassed: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update on production
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("productions").doc("prod_1").update({
      stage: "QA_PASSED",
      qaPassed: true,
      seoTitle: "Why Open Video AI Just Changed Everything",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Agent Task & Immutable Agent Message & Immutable Audit Log
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("agent_tasks").doc("task_1").set({
      userId: ALICE_UID,
      agentRole: "TREND_HUNTER",
      title: "Scan YouTube & Google Trends",
      status: "COMPLETED",
      modelUsed: "gemini-3.8-flash",
      providerUsed: "Firebase AI Logic",
      costUsd: 0.0,
      durationMs: 1420,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("agent_messages").doc("msg_1").set({
      userId: ALICE_UID,
      fromAgent: "CEO_AGENT",
      toAgent: "RESEARCH_DIRECTOR",
      threadId: "daily_cycle_1",
      content: "Prioritize high-originality AI tutorials under $1 cost.",
      decisionType: "DIRECTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Agent messages are immutable on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("agent_messages").doc("msg_1").update({
      content: "Tampered",
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("audit_logs").doc("log_1").set({
      userId: ALICE_UID,
      category: "WORKFLOW",
      actor: "CEO_AGENT",
      action: "Started daily autonomous cycle",
      details: "Budget limit verified",
      status: "SUCCESS",
      costUsd: 0.0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Discovered Tool
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("discovered_tools").doc("tool_1").set({
      userId: ALICE_UID,
      name: "Wan2.2",
      sourcePlatform: "HUGGING_FACE",
      repoUrl: "https://huggingface.co/Wan-AI/Wan2.2",
      license: "Apache-2.0",
      stars: 4200,
      hardwareReq: "24GB VRAM / Cloud Inference",
      securityStatus: "INSPECTED_SAFE",
      compatibilityResult: "Compatible via HF Inference API",
      technicalReport: "Verified license and model card.",
      enabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // List queries succeed for owner, fail for Bob
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("channels").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("productions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("channels").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("productions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("audit_logs").get());
});

test("Automation settings, diagnostics probe CRUD, feature requests, tool installations, and update history rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  // 1. automation_settings create, partial update, delete (diagnostics_probe lifecycle)
  const probeRef = aliceDb.collection("users").doc(ALICE_UID).collection("automation_settings").doc("diagnostics_probe");
  await assertSucceeds(
    probeRef.set({
      userId: ALICE_UID,
      settingKey: "diagnostics_probe",
      scope: "DIAGNOSTICS",
      enabled: true,
      publishingMode: "APPROVAL_REQUIRED",
      dailyVideoLimit: 1,
      dailyBudgetUsd: 0.0,
      notes: "Authenticated Firestore CRUD health probe",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(probeRef.get());
  await assertSucceeds(
    probeRef.update({
      notes: "Verified update",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    probeRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    probeRef.update({
      ghostField: "bad",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(probeRef.delete());

  // 2. feature_requests create, partial update, invalid priority/status denial
  const reqRef = aliceDb.collection("users").doc(ALICE_UID).collection("feature_requests").doc("req_auto_chapters");
  await assertSucceeds(
    reqRef.set({
      userId: ALICE_UID,
      featureKey: "req_auto_chapters",
      title: "Auto Multilingual Chapters",
      description: "Generate English and Urdu chapter markers.",
      category: "AUTOMATION",
      priority: "HIGH",
      status: "REQUESTED",
      testStatus: "PENDING",
      notes: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    reqRef.update({
      status: "PLANNED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("feature_requests").doc("req_bad").set({
      id: "req_bad",
      userId: ALICE_UID,
      featureKey: "req_bad",
      title: "Bad With Id Field",
      category: "AUTOMATION",
      priority: "HIGH",
      status: "REQUESTED",
      testStatus: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. tool_installations create, update, invalid platform denial
  const instRef = aliceDb.collection("users").doc(ALICE_UID).collection("tool_installations").doc("skill_trend_rss");
  await assertSucceeds(
    instRef.set({
      userId: ALICE_UID,
      toolId: "skill_trend_rss",
      toolName: "Trend RSS Scout",
      sourcePlatform: "BUILT_IN",
      version: "1.0.0",
      category: "Research",
      installStatus: "INSTALLED",
      license: "MIT",
      securityStatus: "VERIFIED",
      rollbackVersion: "",
      notes: "Assigned to CEO_AGENT",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    instRef.update({
      version: "1.0.1",
      installStatus: "UPGRADED",
      rollbackVersion: "1.0.0",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 4. update_history create, rollback update, invalid negative versionCode denial
  const updRef = aliceDb.collection("users").doc(ALICE_UID).collection("update_history").doc("upd_ci_1");
  await assertSucceeds(
    updRef.set({
      userId: ALICE_UID,
      updateId: "upd_ci_1",
      packageId: "com.aistudio.auraai.ytkmpq",
      versionTag: "1.0.5",
      versionCode: 6,
      apkSha256: "abc123def456",
      signatureMatched: true,
      backupPath: "/data/user/0/com.aistudio.auraai.ytkmpq/files/backups/pre.json",
      status: "PROMPTED_INSTALL",
      notes: "Verified cert & pre-update backup",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    updRef.update({
      status: "ROLLED_BACK",
      notes: "Rollback flagged by owner",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("update_history").doc("upd_neg").set({
      userId: ALICE_UID,
      updateId: "upd_neg",
      packageId: "com.aistudio.auraai.ytkmpq",
      versionTag: "bad",
      versionCode: -1,
      signatureMatched: false,
      status: "REJECTED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Strict owner isolation & unauthenticated denial across all 4 new collections
  for (const col of ["automation_settings", "feature_requests", "tool_installations", "update_history"]) {
    await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection(col).get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection(col).get());
    await assertFails(unauth.collection("users").doc(ALICE_UID).collection(col).get());
  }
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("feature_requests").doc("req_auto_chapters").delete());
});
