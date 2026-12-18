import { expect, test } from "@playwright/test";
import {
  CASE_ID,
  DOCUMENT_ID,
  fulfillJson,
  mockMe,
  mockOidc,
  mockPublicSite,
  ok,
  ORG_ID,
  seedOidcUser,
} from "../../fixtures/api";

const openCase = {
  id: CASE_ID,
  reference: "KV-2026-AB12CD34",
  status: "IN_PROGRESS",
  organizationId: ORG_ID,
  applicant: { displayName: "Awa Diallo", email: "awa@example.test" },
  procedureDefinitionId: "22222222-2222-2222-2222-222222222222",
  procedureCode: "VISA-GW",
  procedureNameI18n: { fr: "Visa tourisme" },
  procedureVersionId: "55555555-5555-5555-5555-555555555555",
  procedureVersionNumber: 1,
  applicantFacts: { nationality: "FR" },
  eligibilityPassed: true,
  createdAt: "2026-10-20T08:00:00Z",
  nextAction: "WAIT_PROCESSING",
  estimatedInstructionDays: 10,
};

function document(status: string) {
  return {
    id: DOCUMENT_ID,
    requirementCode: "PASSPORT",
    originalFilename: "passeport.pdf",
    status,
    contentType: "application/pdf",
  };
}

test.beforeEach(async ({ page }) => {
  await mockOidc(page);
  await mockPublicSite(page);
});

async function openCaseAsAgent(page: import("@playwright/test").Page) {
  await seedOidcUser(page, { clientId: "agent-portal", roles: ["AGENT"], name: "Agent Test" });
  await mockMe(page, ["AGENT"]);
  await page.route("**/api/v1/agent/cases**", (route) =>
    fulfillJson(route, {
      content: [openCase],
      totalElements: 1,
      page: 0,
      size: 50,
      totalPages: 1,
      first: true,
      last: true,
    }),
  );
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "File des dossiers" })).toBeVisible();
  await page.getByText("KV-1234").click();
  await expect(page.getByRole("heading", { name: "Pièces" })).toBeVisible();
}

test("un agent voit le blocage puis clôture le dossier", async ({ page }) => {
  let caseStatus = "IN_PROGRESS";
  let documentStatus = "UPLOADED";
  let completeCalls = 0;

  await page.route(`**/api/v1/cases/${CASE_ID}**`, async (route) => {
    const url = route.request().url();
    const method = route.request().method();
    if (method === "POST" && url.endsWith("/complete")) {
      completeCalls += 1;
      if (documentStatus !== "ACCEPTED") {
        await fulfillJson(route, { success: false, messageKey: "error.case.documents_pending" }, 400);
        return;
      }
      caseStatus = "COMPLETED";
      await fulfillJson(route, ok({ ...openCase, status: caseStatus, nextAction: "NONE" }));
      return;
    }
    if (method === "POST" && url.endsWith("/accept")) {
      documentStatus = "ACCEPTED";
      await fulfillJson(route, ok(document(documentStatus)));
      return;
    }
    if (method === "GET" && url.includes("/documents")) {
      await fulfillJson(route, ok([document(documentStatus)]));
      return;
    }
    if (method === "GET" && url.includes("/history")) {
      await fulfillJson(
        route,
        ok(
          caseStatus === "COMPLETED"
            ? [{ id: "hist-1", eventType: "CASE_COMPLETED", actorKind: "AGENT", occurredAt: "2026-10-28T10:00:00Z" }]
            : [],
        ),
      );
      return;
    }
    if (method === "GET" && /\/cases\/[^/]+$/.test(url)) {
      await fulfillJson(route, ok({ ...openCase, status: caseStatus, nextAction: caseStatus === "COMPLETED" ? "NONE" : "WAIT_PROCESSING" }));
      return;
    }
    await fulfillJson(route, ok([]));
  });

  await openCaseAsAgent(page);
  await expect(page.getByRole("button", { name: "Clôturer le dossier" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Annuler le dossier" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Rejeter" })).toBeVisible();

  await page.getByRole("button", { name: "Clôturer le dossier" }).click();
  await expect(page.getByRole("alert")).toContainText("Toutes les pièces exigées doivent être acceptées avant la clôture.");
  expect(completeCalls).toBe(1);
  await expect(page.getByText("En cours")).toBeVisible();

  await page.getByRole("button", { name: "Accepter" }).click();
  await expect(page.getByText("Accepté", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Clôturer le dossier" }).click();
  await expect(page.getByText("Terminé")).toBeVisible();
  await expect(page.getByText("Le dossier a été clôturé.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Clôturer le dossier" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Annuler le dossier" })).toHaveCount(0);
  expect(completeCalls).toBe(2);
});

test("un agent rejette une pièce déposée", async ({ page }) => {
  let documentStatus = "UPLOADED";

  await page.route(`**/api/v1/cases/${CASE_ID}**`, async (route) => {
    const url = route.request().url();
    const method = route.request().method();
    if (method === "POST" && url.endsWith("/reject")) {
      documentStatus = "REJECTED";
      await fulfillJson(route, ok(document(documentStatus)));
      return;
    }
    if (method === "GET" && url.includes("/documents")) {
      await fulfillJson(route, ok([document(documentStatus)]));
      return;
    }
    if (method === "GET" && /\/cases\/[^/]+$/.test(url)) {
      await fulfillJson(route, ok(openCase));
      return;
    }
    await fulfillJson(route, ok([]));
  });

  await openCaseAsAgent(page);
  await page.getByRole("button", { name: "Rejeter" }).click();
  await page.getByLabel("Motif (liste)").selectOption("document.correction.mismatch");
  await page.getByRole("button", { name: "Confirmer le rejet" }).click();
  await expect(page.getByText("Rejeté", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Rejeter" })).toHaveCount(0);
});
