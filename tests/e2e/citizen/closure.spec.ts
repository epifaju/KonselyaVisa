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

function closedCase(status: "COMPLETED" | "CANCELLED") {
  return {
    id: CASE_ID,
    reference: "KV-2026-AB12CD34",
    status,
    procedureDefinitionId: PROCEDURE_ID,
    procedureCode: "VISA-GW",
    procedureNameI18n: { fr: "Visa tourisme" },
    procedureVersionId: "55555555-5555-5555-5555-555555555555",
    procedureVersionNumber: 1,
    applicant: { displayName: "Awa Diallo", email: "awa@example.test" },
    applicantFacts: {},
    eligibilityPassed: true,
    nextAction: "NONE",
    listActionMessageKey: "case.list_action.NONE",
    listSubtitleMessageKey: status === "CANCELLED" ? "cases.nextStep.CANCELLED" : "case.list_subtitle.NONE",
    listUrgencyGroup: "CLOSED",
    createdAt: "2026-10-20T08:00:00Z",
  };
}

async function openClosedCase(page: import("@playwright/test").Page, status: "COMPLETED" | "CANCELLED") {
  const item = closedCase(status);
  await mockOidc(page);
  await mockPublicSite(page);
  await seedOidcUser(page, { clientId: "citizen-portal", roles: ["CITIZEN"], name: "Awa Diallo" });
  await mockMe(page, ["CITIZEN"]);
  await page.route("**/api/v1/cases**", async (route) => {
    const url = route.request().url();
    if (url.includes("/documents") || url.includes("/orders") || url.includes("/appointments")) {
      await fulfillJson(route, ok([]));
      return;
    }
    if (url.includes(`/cases/${CASE_ID}`)) {
      await fulfillJson(route, ok(item));
      return;
    }
    await fulfillJson(route, {
      content: [item],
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
  await page.getByText("Clôturés").click();
  await page.getByRole("button", { name: "Consulter" }).click();
}

test("un citoyen voit un dossier clôturé sans action à faire", async ({ page }) => {
  await openClosedCase(page, "COMPLETED");
  await expect(page.getByRole("heading", { name: "Dossier clôturé" })).toBeVisible();
  await expect(page.getByText("Le consulat a terminé l’instruction. Aucune action n’est plus demandée sur ce dossier.")).toBeVisible();
  await expect(page.locator("input[type=file]")).toHaveCount(0);
  await expect(page.getByRole("heading", { name: "Pièces à déposer" })).toHaveCount(0);
});

test("un citoyen voit un dossier annulé", async ({ page }) => {
  await openClosedCase(page, "CANCELLED");
  await expect(page.getByRole("heading", { name: "Dossier annulé" })).toBeVisible();
  await expect(page.getByText("Ce dossier est annulé. Les dépôts et le paiement sont fermés.")).toBeVisible();
  await expect(page.locator("input[type=file]")).toHaveCount(0);
});
