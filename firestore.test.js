const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_123";
const BOB_UID = "bob_dev_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validWorkspacePayload(userId, now = new Date(Date.now() - 2000)) {
  return {
    userId,
    name: "E-Commerce Core API",
    basePath: "/api/v1",
    description: "Dynamic mock environment for checkout flows",
    defaultLatencyMs: 120,
    serverPort: 8989,
    active: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validEndpointPayload(
  userId,
  workspaceId,
  now = new Date(Date.now() - 2000)
) {
  return {
    userId,
    workspaceId,
    name: "Create Order",
    method: "POST",
    path: "/orders",
    statusCode: 201,
    latencyMs: 85,
    responseBody: '{"orderId":"ord_991","status":"CREATED"}',
    requestSchema: '{"type":"object","required":["sku","qty"]}',
    responseSchema: '{"type":"object","required":["orderId","status"]}',
    headersJson: '{"Content-Type":"application/json"}',
    enabled: true,
    validateContract: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validLogPayload(
  userId,
  workspaceId,
  endpointId,
  now = new Date(Date.now() - 2000)
) {
  return {
    userId,
    workspaceId,
    endpointId,
    method: "POST",
    requestPath: "/api/v1/orders",
    statusCode: 201,
    simulatedLatencyMs: 85,
    evaluationMs: 1.42,
    requestBody: '{"sku":"BOOK-1","qty":2}',
    responseBody: '{"orderId":"ord_991","status":"CREATED"}',
    validationStatus: "PASSED",
    validationSummary: "Contract verified in 1.42 ms",
    createdAt: now,
  };
}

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

test("Unauthenticated requests to workspaces, endpoints, and logs are rejected", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("workspaces").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("workspaces")
      .doc("ws_1")
      .set(validWorkspacePayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("workspaces")
      .doc("ws_1")
      .collection("endpoints")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("workspaces")
      .doc("ws_1")
      .collection("logs")
      .get()
  );
});

test("Owner can list empty workspaces, create workspace, partially update, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const wsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("workspaces");

  // Empty collection list must succeed (no existing() inspection in list rule)
  await assertSucceeds(wsCol.get());

  // Create workspace
  await assertSucceeds(wsCol.doc("ws_1").set(validWorkspacePayload(ALICE_UID)));

  // Partial update preserving createdAt and userId
  await assertSucceeds(
    wsCol.doc("ws_1").update({
      name: "E-Commerce v2",
      defaultLatencyMs: 250,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on create
  await assertFails(
    wsCol.doc("ws_ghost").set({
      ...validWorkspacePayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    wsCol.doc("ws_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject future timestamp
  await assertFails(
    wsCol.doc("ws_future").set(
      validWorkspacePayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  await assertSucceeds(wsCol.doc("ws_1").delete());
});

test("Owner can create, update, query, and delete endpoints inside owned workspace", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const wsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("workspaces")
    .doc("ws_1");
  await assertSucceeds(wsRef.set(validWorkspacePayload(ALICE_UID)));

  const epCol = wsRef.collection("endpoints");
  await assertSucceeds(epCol.get());

  // Create valid endpoint (NO @DocumentId `id` field)
  await assertSucceeds(
    epCol.doc("ep_1").set(validEndpointPayload(ALICE_UID, "ws_1"))
  );

  // Reject @DocumentId `id` key in payload
  await assertFails(
    epCol.doc("ep_bad_id").set({
      id: "ep_bad_id",
      ...validEndpointPayload(ALICE_UID, "ws_1"),
    })
  );

  // Reject invalid HTTP method or path without leading slash
  await assertFails(
    epCol.doc("ep_bad_method").set({
      ...validEndpointPayload(ALICE_UID, "ws_1"),
      method: "TRACE",
    })
  );
  await assertFails(
    epCol.doc("ep_bad_path").set({
      ...validEndpointPayload(ALICE_UID, "ws_1"),
      path: "orders",
    })
  );

  // Partial update on endpoint
  await assertSucceeds(
    epCol.doc("ep_1").update({
      statusCode: 422,
      latencyMs: 450,
      enabled: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject workspaceId tampering on update
  await assertFails(
    epCol.doc("ep_1").update({
      workspaceId: "ws_other",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create immutable request logs and list them; updates are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const wsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("workspaces")
    .doc("ws_1");
  await assertSucceeds(wsRef.set(validWorkspacePayload(ALICE_UID)));

  const logCol = wsRef.collection("logs");
  await assertSucceeds(
    logCol.doc("log_1").set(validLogPayload(ALICE_UID, "ws_1", "ep_1"))
  );
  await assertSucceeds(logCol.orderBy("createdAt", "desc").limit(50).get());

  // Logs are immutable: updates must fail
  await assertFails(
    logCol.doc("log_1").update({
      validationStatus: "FAILED",
    })
  );
});

test("Cross-user isolation: Bob cannot read or write Alice's workspaces, endpoints, or logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const wsRef = db
      .collection("users")
      .doc(ALICE_UID)
      .collection("workspaces")
      .doc("ws_alice");
    await wsRef.set(validWorkspacePayload(ALICE_UID));
    await wsRef
      .collection("endpoints")
      .doc("ep_alice")
      .set(validEndpointPayload(ALICE_UID, "ws_alice"));
    await wsRef
      .collection("logs")
      .doc("log_alice")
      .set(validLogPayload(ALICE_UID, "ws_alice", "ep_alice"));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceWsRef = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("workspaces")
    .doc("ws_alice");

  await assertFails(aliceWsRef.get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("workspaces").get()
  );
  await assertFails(aliceWsRef.update({ name: "Hijacked" }));
  await assertFails(aliceWsRef.delete());
  await assertFails(aliceWsRef.collection("endpoints").get());
  await assertFails(
    aliceWsRef
      .collection("endpoints")
      .doc("ep_bob")
      .set(validEndpointPayload(BOB_UID, "ws_alice"))
  );
  await assertFails(aliceWsRef.collection("logs").get());
});
