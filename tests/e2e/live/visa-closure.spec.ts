import { expect, test, type APIRequestContext, type Page } from "@playwright/test";

const jpeg = Buffer.from([
  0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46, 0x00, 0x01,
  0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0xff, 0xd9,
]);

function shortReference(reference: string): string {
  const prefix = reference.match(/^[A-Za-z]+/)?.[0]?.toUpperCase() ?? "KV";
  const digits = reference.replace(/\D/g, "");
  const tail = digits.length >= 4 ? digits.slice(-4) : digits.padStart(4, "0");
  return `${prefix}-${tail}`;
}

async function signIn(page: Page, username: string, password: string) {
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      await page.waitForURL(/\/realms\/konselyavisa\//, { timeout: 20_000 });
      break;
    } catch (error) {
      if (attempt === 2) {
        throw error;
      }
      await page.reload();
    }
  }
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(password);
  await page.locator("#kc-login").click();
}

async function openCitizenCase(page: Page): Promise<string> {
  await page.goto("/");
  await page.getByRole("button", { name: "Se connecter" }).click();
  await expect(page.getByRole("button", { name: "Continuer sans compte" })).toBeVisible();
  await page.getByRole("button", { name: "Se connecter" }).click();
  await signIn(page, "citizen.dev", "CitizenDev!23");
  await expect(page.getByRole("heading", { name: "Mes dossiers" })).toBeVisible();

  await page.getByRole("button", { name: "Nouvelle démarche" }).click();
  await expect(page.getByRole("heading", { name: "Pour quel pays cette démarche est-elle destinée ?" })).toBeVisible();
  await page.getByRole("radio", { name: /Guinée-Bissau/ }).click();
  await page.getByRole("button", { name: "Continuer" }).click();

  await expect(page.getByRole("heading", { name: "Quelle formalité souhaitez-vous ?" })).toBeVisible();
  await page.getByRole("radio", { name: /^Visa touristique/ }).click();
  await page.getByRole("button", { name: "Continuer" }).click();

  await expect(page.getByRole("heading", { name: "Quelle est la nationalité du passeport ?" })).toBeVisible();
  await page.getByRole("radio", { name: /France/ }).click();
  await page.getByRole("button", { name: "Continuer" }).click();

  await expect(page.getByRole("heading", { name: "Votre passeport est-il encore valable au moins 6 mois ?" })).toBeVisible();
  await page.getByRole("radio", { name: "Oui, plus de 6 mois" }).click();
  await page.getByRole("button", { name: "Continuer" }).click();

  await page.getByRole("checkbox").check();
  const created = page.waitForResponse(
    (response) =>
      response.url().includes("/api/v1/cases") &&
      response.request().method() === "POST" &&
      response.ok() &&
      !response.url().includes("/documents"),
  );
  await page.getByRole("button", { name: "Créer le dossier" }).click();
  const body = (await (await created).json()) as { data?: { reference?: string } };
  const reference = body.data?.reference;
  expect(reference).toBeTruthy();

  await expect(page.getByRole("heading", { name: "Pièces à déposer" })).toBeVisible();
  await page.locator("input[type=file]").nth(0).setInputFiles({
    name: "passeport.jpg",
    mimeType: "image/jpeg",
    buffer: Buffer.concat([jpeg, Buffer.from("passeport")]),
  });
  await expect(page.getByText(/Déposé le/)).toHaveCount(1);
  await page.locator("input[type=file]").nth(0).setInputFiles({
    name: "photo.jpg",
    mimeType: "image/jpeg",
    buffer: Buffer.concat([jpeg, Buffer.from("photo")]),
  });
  await expect(page.getByRole("heading", { name: "Paiement" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Pièces — 2 documents déposés" })).toBeVisible();

  await page.getByRole("button", { name: "Voir le montant" }).click();
  await page.getByRole("button", { name: "Payer et transmettre le dossier" }).click();
  await expect(page.getByRole("heading", { name: "Réserver votre rendez-vous de dépôt" })).toBeVisible();
  await page.getByRole("button", { name: "Confirmer ce rendez-vous" }).click();
  await expect(page.getByRole("heading", { name: "Dossier en instruction" })).toBeVisible();
  return reference!;
}

async function openAgent(page: Page) {
  await page.goto("http://localhost:5176/");
  await page.getByRole("button", { name: "Se connecter" }).click();
  await signIn(page, "agent.dev", "AgentDev!23");
  await expect(page.getByRole("heading", { name: "File des dossiers" })).toBeVisible();
}

function datetimeLocal(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

async function createOpenSlot(page: Page) {
  await page.getByRole("button", { name: "Créneaux" }).click();
  await expect(page.getByRole("heading", { name: "Créneaux" })).toBeVisible();
  const location = `Guichet live ${Date.now()}`;
  const start = new Date();
  start.setDate(start.getDate() + 7);
  start.setHours(10, 0, 0, 0);
  const end = new Date(start.getTime() + 30 * 60 * 1000);
  await page.getByLabel("Lieu (FR)").fill(location);
  await setDateTime(page.getByLabel("Début"), datetimeLocal(start));
  await setDateTime(page.getByLabel("Fin"), datetimeLocal(end));
  const created = page.waitForResponse(
    (response) =>
      response.url().includes("/api/v1/appointment-slots") &&
      response.request().method() === "POST" &&
      !response.url().includes("/cancel"),
  );
  await page.getByRole("button", { name: "Créer le créneau" }).click();
  expect((await created).ok()).toBeTruthy();
  await expect(page.getByText("Ouvert").first()).toBeVisible();
}

async function setDateTime(locator: ReturnType<Page["getByLabel"]>, value: string) {
  await locator.evaluate((element, next) => {
    const input = element as HTMLInputElement;
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
    setter?.call(input, next);
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
  }, value);
}

async function closeAsAgent(page: Page, reference: string) {
  await page.getByRole("button", { name: "Dossiers" }).click();
  await expect(page.getByRole("heading", { name: "File des dossiers" })).toBeVisible();
  await page.getByRole("cell", { name: shortReference(reference), exact: true }).click();
  await expect(page.getByRole("heading", { name: reference })).toBeVisible();

  for (const code of ["PASSPORT", "PHOTO"]) {
    const row = page.locator("li").filter({ hasText: code });
    await row.getByRole("button", { name: "Accepter" }).click();
    await expect(row.getByText("Accepté", { exact: true })).toBeVisible();
  }

  await page.getByRole("button", { name: "Clôturer le dossier" }).click();
  await expect(page.getByText(/· Terminé/)).toBeVisible();
  await expect(page.getByText("Le dossier a été clôturé.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Clôturer le dossier" })).toHaveCount(0);
}

async function citizenAccessToken(request: APIRequestContext): Promise<string> {
  const response = await request.post(
    "http://localhost:8081/realms/konselyavisa/protocol/openid-connect/token",
    {
      form: {
        grant_type: "password",
        client_id: "citizen-portal",
        username: "citizen.dev",
        password: "CitizenDev!23",
      },
    },
  );
  expect(response.ok()).toBeTruthy();
  const body = (await response.json()) as { access_token?: string };
  expect(body.access_token).toBeTruthy();
  return body.access_token!;
}

async function expectCaseCompleted(request: APIRequestContext, reference: string) {
  const token = await citizenAccessToken(request);
  const response = await request.get("http://127.0.0.1:18083/api/v1/cases?size=50", {
    headers: { Authorization: `Bearer ${token}` },
  });
  expect(response.ok()).toBeTruthy();
  const body = (await response.json()) as {
    content?: { reference?: string; status?: string }[];
  };
  const match = (body.content ?? []).find((item) => item.reference === reference);
  expect(match?.status).toBe("COMPLETED");
}

async function expectClosureMail(request: APIRequestContext, reference: string) {
  let messageId = "";
  await expect
    .poll(
      async () => {
        const response = await request.get(
          `http://localhost:8029/api/v1/search?query=${encodeURIComponent(reference)}`,
        );
        if (!response.ok()) {
          return "";
        }
        const body = (await response.json()) as {
          messages?: { ID?: string; Subject?: string }[];
        };
        const closed = (body.messages ?? []).find((message) =>
          (message.Subject ?? "").includes(`Dossier clôturé ${reference}`),
        );
        messageId = closed?.ID ?? "";
        return messageId;
      },
      { timeout: 60_000 },
    )
    .not.toBe("");

  const detail = await request.get(`http://localhost:8029/api/v1/message/${messageId}`);
  expect(detail.ok()).toBeTruthy();
  const mail = (await detail.json()) as { Subject?: string; Text?: string; HTML?: string };
  const combined = `${mail.Subject ?? ""}\n${mail.Text ?? ""}\n${mail.HTML ?? ""}`;
  expect(combined).toContain(reference);
  expect(combined.toLowerCase()).not.toMatch(/passportnumber|passeport\s*n[o°]|nationalid/);
  expect(combined).not.toMatch(/\b[A-Z]{1,2}[0-9]{6,9}\b/);
}

test("un visa France vers Guinée-Bissau se clôture et Mailpit reçoit l’avis", async ({ page, browser, request }) => {
  const agentContext = await browser.newContext();
  const agent = await agentContext.newPage();
  let reference = "";
  try {
    await openAgent(agent);
    await createOpenSlot(agent);
    reference = await openCitizenCase(page);
    await closeAsAgent(agent, reference);
  } finally {
    await agentContext.close();
  }

  await page.getByRole("button", { name: "Retour à mes dossiers" }).click();
  await expect(page.getByRole("heading", { name: "Mes dossiers" })).toBeVisible();
  await page.getByText("Clôturés").click();
  const closedCard = page.locator("li").filter({ hasText: shortReference(reference) });
  await closedCard.getByRole("button", { name: "Consulter" }).click();
  await expect(page.getByRole("heading", { name: "Dossier clôturé" })).toBeVisible();
  await expect(
    page.getByText("Le consulat a terminé l’instruction. Aucune action n’est plus demandée sur ce dossier."),
  ).toBeVisible();
  await expectCaseCompleted(request, reference);
  await expectClosureMail(request, reference);
});
