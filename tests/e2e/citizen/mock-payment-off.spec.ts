import { expect, test } from "@playwright/test";
import {
  CASE_ID,
  fulfillJson,
  mockMe,
  mockOidc,
  mockPublicSite,
  ok,
  PROCEDURE_ID,
  seedOidcUser,
  visaProcedure,
} from "../../fixtures/api";

const payableCase = {
  id: CASE_ID,
  reference: "KV-2026-AB12CD34",
  status: "CREATED",
  procedureDefinitionId: PROCEDURE_ID,
  procedureCode: "VISA-GW",
  procedureNameI18n: { fr: "Visa tourisme" },
  procedureVersionId: "55555555-5555-5555-5555-555555555555",
  procedureVersionNumber: 1,
  applicant: { displayName: "Awa Diallo", email: "awa@example.test" },
  applicantFacts: {},
  eligibilityPassed: true,
  nextAction: "PAY",
  listActionMessageKey: "cases.open",
  listSubtitleMessageKey: "cases.nextStep.CREATED",
  listUrgencyGroup: "ACTION_REQUIRED",
  createdAt: "2026-10-20T08:00:00Z",
};

const pendingMockOrder = {
  id: "77777777-7777-7777-7777-777777777777",
  caseId: CASE_ID,
  reference: "ORD-1",
  currency: "EUR",
  amountMinor: 8500,
  status: "PENDING_PAYMENT",
  providerCode: "MOCK",
  mockPaymentEnabled: false,
  payment: {
    id: "88888888-8888-8888-8888-888888888888",
    providerCode: "MOCK",
    providerReference: "mock_pending_ref",
    status: "PENDING",
    checkoutUrl: "/api/v1/payments/webhooks/MOCK?ref=mock_pending_ref",
  },
};

test("MOCK off : le citoyen ne peut pas marquer la commande PAID depuis le navigateur", async ({ page }) => {
  const mockWebhookCalls: { url: string; status: number }[] = [];
  page.on("response", (response) => {
    if (response.url().includes("/api/v1/payments/webhooks/MOCK")) {
      mockWebhookCalls.push({ url: response.url(), status: response.status() });
    }
  });

  await mockOidc(page);
  await mockPublicSite(page);
  await seedOidcUser(page, { clientId: "citizen-portal", roles: ["CITIZEN"], name: "Awa Diallo" });
  await mockMe(page, ["CITIZEN"]);
  await page.route("**/api/v1/payments/webhooks/MOCK", async (route) => {
    mockWebhookCalls.push({ url: route.request().url(), status: 599 });
    await fulfillJson(route, { success: false, messageKey: "error.payment.mock_disabled" }, 403);
  });
  await page.route("**/api/v1/cases**", async (route) => {
    const url = route.request().url();
    if (url.includes("/documents") || url.includes("/appointments")) {
      await fulfillJson(route, ok([]));
      return;
    }
    if (url.includes("/orders")) {
      await fulfillJson(route, ok([pendingMockOrder]));
      return;
    }
    if (url.includes(`/cases/${CASE_ID}`)) {
      await fulfillJson(route, ok(payableCase));
      return;
    }
    await fulfillJson(route, {
      content: [payableCase],
      totalElements: 1,
      page: 0,
      size: 50,
      totalPages: 1,
      first: true,
      last: true,
    });
  });
  await page.route("**/api/v1/procedures/**", (route) => fulfillJson(route, ok(visaProcedure())));
  await page.route("**/api/v1/appointment-slots**", (route) => fulfillJson(route, ok([])));

  await page.goto("/");
  await page.getByRole("button", { name: "Ouvrir" }).click();
  await expect(page.getByRole("heading", { name: "Paiement" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Payer et transmettre le dossier" })).toHaveCount(0);
  await expect(
    page.getByText("Le paiement de démonstration n’est pas disponible. Le dossier reste en attente tant que le paiement n’est pas confirmé."),
  ).toBeVisible();
  expect(mockWebhookCalls.filter((call) => call.status >= 200 && call.status < 300)).toEqual([]);
  expect(mockWebhookCalls).toEqual([]);
});
