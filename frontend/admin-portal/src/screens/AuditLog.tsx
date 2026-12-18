import { useQuery } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { apiGet, type PageResponse } from "@/api/client";

type AuditRow = {
  id: string;
  actorSubject: string | null;
  action: string;
  resourceType: string;
  resourceId: string | null;
  details: Record<string, unknown>;
  createdAt: string;
};

type Props = { token: string };

function textDetail(details: Record<string, unknown>, key: string): string | null {
  const value = details[key];
  return typeof value === "string" && value.trim() ? value : null;
}

function resourceLabel(row: AuditRow, t: (key: string, options?: { defaultValue?: string }) => string): string {
  const details = row.details ?? {};
  const typeLabel = t(`audit.resources.${row.resourceType}`, { defaultValue: row.resourceType });
  if (row.resourceType === "CASE") {
    const reference = textDetail(details, "reference");
    return reference ? `${typeLabel} · ${reference}` : typeLabel;
  }
  if (row.resourceType === "DOCUMENT") {
    const code = textDetail(details, "requirementCode");
    const decision = textDetail(details, "decision");
    return [typeLabel, code, decision].filter(Boolean).join(" · ");
  }
  if (row.resourceType === "PAYMENT") {
    const provider = textDetail(details, "providerCode");
    return provider ? `${typeLabel} · ${provider}` : typeLabel;
  }
  return typeLabel;
}

export function AuditLog({ token }: Props) {
  const { t, i18n } = useTranslation();
  const query = useQuery({
    queryKey: ["audit-logs"],
    queryFn: async () => apiGet<PageResponse<AuditRow>>(token, "/api/v1/audit-logs?size=50"),
  });

  if (query.isLoading) {
    return <p className="text-muted-foreground">{t("common.loading")}</p>;
  }
  if (query.isError) {
    return (
      <p className="text-destructive" role="alert">
        {t("audit.loadError")}
      </p>
    );
  }

  const rows = query.data?.content ?? [];
  return (
    <section className="space-y-4">
      <div>
        <h2 className="text-heading-2 font-medium text-foreground">{t("audit.title")}</h2>
        <p className="mt-1 text-body-sm text-muted-foreground">{t("audit.hint")}</p>
      </div>
      {rows.length === 0 ? (
        <p className="text-muted-foreground">{t("audit.empty")}</p>
      ) : (
        <div className="overflow-x-auto rounded-lg border">
          <table className="w-full text-left text-body-sm">
            <thead className="bg-muted/40 text-caption text-muted-foreground">
              <tr>
                <th className="px-3 py-2 font-medium">{t("audit.when")}</th>
                <th className="px-3 py-2 font-medium">{t("audit.action")}</th>
                <th className="px-3 py-2 font-medium">{t("audit.resource")}</th>
                <th className="px-3 py-2 font-medium">{t("audit.actor")}</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.id} className="border-t">
                  <td className="px-3 py-2 whitespace-nowrap">
                    {new Date(row.createdAt).toLocaleString(i18n.language)}
                  </td>
                  <td className="px-3 py-2">{t(`audit.actions.${row.action}`, { defaultValue: row.action })}</td>
                  <td className="px-3 py-2">{resourceLabel(row, t)}</td>
                  <td className="px-3 py-2">{row.actorSubject ? t("audit.actorRecorded") : "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
