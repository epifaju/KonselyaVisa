import { expect, test } from "@playwright/test";
import { fulfillJson, mockMe, mockOidc, mockPublicSite, ok, seedOidcUser } from "../../fixtures/api";

const dpa = {
  id: "77777777-7777-7777-7777-777777777777",
  version: "2026.09",
  status: "ACTIVE",
  retentionDays: 1825,
  processorLegalName: "KonselyaVisa Platform Operator",
  controllerNameI18n: { fr: "Consulat démo" },
  summaryI18n: { fr: "Accord de sous-traitance version API." },
  documentUri: null,
  acceptedAt: "2026-09-20T08:00:00Z",
  acceptedByLabel: "seed",
};

test("un BUSINESS_ADMIN accepte le DPA affiché depuis l’API", async ({ page }) => {
  await mockOidc(page);
  await mockPublicSite(page);
  await seedOidcUser(page, { clientId: "agent-portal", roles: ["BUSINESS_ADMIN"], name: "Admin Test" });
  await mockMe(page, ["BUSINESS_ADMIN"]);
  await page.route("**/api/v1/agent/cases**", (route) =>
    fulfillJson(route, { content: [], totalElements: 0, page: 0, size: 50, totalPages: 0, first: true, last: true }),
  );

  let current = { ...dpa };
  await page.route("**/api/v1/organizations/me/dpa", async (route) => {
    if (route.request().method() === "GET") {
      await fulfillJson(route, ok(current));
      return;
    }
    await route.fallback();
  });
  await page.route("**/api/v1/organizations/me/dpa/accept", async (route) => {
    const body = route.request().postDataJSON() as { version: string; controllerNameI18n: { fr: string } };
    expect(body.version).toBe("2026.09");
    current = {
      ...current,
      id: "88888888-8888-8888-8888-888888888888",
      controllerNameI18n: { fr: body.controllerNameI18n.fr || current.controllerNameI18n.fr },
      acceptedByLabel: "Admin Test",
    };
    await fulfillJson(route, ok(current));
  });

  await page.goto("/");
  await page.getByRole("button", { name: "DPA" }).click();
  await expect(page.getByRole("heading", { name: "Accord de sous-traitance (DPA)" })).toBeVisible();
  await expect(page.getByText("2026.09")).toBeVisible();
  await expect(page.getByText("Accord de sous-traitance version API.")).toBeVisible();
  await page.getByLabel("Nom du responsable (FR)").fill("Consulat mis à jour");
  await page.getByRole("button", { name: "Accepter l’accord" }).click();
  await expect(page.getByText("Accord enregistré.")).toBeVisible();
  await expect(page.getByText("Consulat mis à jour")).toBeVisible();
});

test("un citoyen n’a pas l’écran d’audit", async ({ page }) => {
  await mockOidc(page);
  await mockPublicSite(page);
  await seedOidcUser(page, { clientId: "agent-portal", roles: ["CITIZEN"], name: "Awa Diallo" });
  await mockMe(page, ["CITIZEN"]);
  await page.goto("/");
  await expect(page.getByText(/rôle agent/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Audit" })).toHaveCount(0);
});
