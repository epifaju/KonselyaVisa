import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { FormEvent, useState } from "react";
import { useTranslation } from "react-i18next";
import { apiGet, apiPost, loc, type ApiResponse } from "@/api/client";
import { Button } from "@/components/ui/button";

type DpaAgreement = {
  id: string;
  version: string;
  status: string;
  retentionDays: number;
  processorLegalName: string;
  controllerNameI18n: Record<string, string>;
  summaryI18n: Record<string, string>;
  documentUri: string | null;
  acceptedAt: string;
  acceptedByLabel: string | null;
};

type Props = { token: string; canAccept: boolean };

export function OrganizationDpa({ token, canAccept }: Props) {
  const { t, i18n } = useTranslation();
  const queryClient = useQueryClient();
  const [controllerFr, setControllerFr] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [accepted, setAccepted] = useState(false);

  const dpaQuery = useQuery({
    queryKey: ["organization-dpa"],
    queryFn: async () => (await apiGet<ApiResponse<DpaAgreement>>(token, "/api/v1/organizations/me/dpa")).data!,
  });

  const accept = useMutation({
    mutationFn: () =>
      apiPost<ApiResponse<DpaAgreement>>(token, "/api/v1/organizations/me/dpa/accept", {
        version: dpaQuery.data?.version,
        controllerNameI18n: {
          fr: controllerFr.trim() || dpaQuery.data?.controllerNameI18n?.fr || "",
        },
      }),
    onSuccess: async () => {
      setAccepted(true);
      setFormError(null);
      await queryClient.invalidateQueries({ queryKey: ["organization-dpa"] });
    },
    onError: () => {
      setAccepted(false);
      setFormError(t("dpa.acceptError"));
    },
  });

  const onAccept = (event: FormEvent) => {
    event.preventDefault();
    if (!controllerFr.trim() && !dpaQuery.data?.controllerNameI18n?.fr) {
      setFormError(t("dpa.controllerRequired"));
      return;
    }
    accept.mutate();
  };

  if (dpaQuery.isLoading) {
    return <p className="text-muted-foreground">{t("common.loading")}</p>;
  }
  if (dpaQuery.isError || !dpaQuery.data) {
    return (
      <p className="text-destructive" role="alert">
        {t("dpa.loadError")}
      </p>
    );
  }

  const dpa = dpaQuery.data;
  return (
    <section className="space-y-6">
      <div>
        <h2 className="text-heading-2 font-medium text-foreground">{t("dpa.title")}</h2>
        <p className="mt-1 text-body-sm text-muted-foreground">{t("dpa.hint")}</p>
      </div>
      <dl className="grid gap-3 rounded-lg border bg-card p-4 md:grid-cols-2">
        <div>
          <dt className="text-caption text-muted-foreground">{t("dpa.version")}</dt>
          <dd className="font-medium">{dpa.version}</dd>
        </div>
        <div>
          <dt className="text-caption text-muted-foreground">{t("dpa.status")}</dt>
          <dd className="font-medium">{t(`dpa.statuses.${dpa.status}`, { defaultValue: dpa.status })}</dd>
        </div>
        <div>
          <dt className="text-caption text-muted-foreground">{t("dpa.retentionDays")}</dt>
          <dd className="font-medium">{dpa.retentionDays}</dd>
        </div>
        <div>
          <dt className="text-caption text-muted-foreground">{t("dpa.processor")}</dt>
          <dd className="font-medium">{dpa.processorLegalName}</dd>
        </div>
        <div className="md:col-span-2">
          <dt className="text-caption text-muted-foreground">{t("dpa.controller")}</dt>
          <dd className="font-medium">{loc(dpa.controllerNameI18n, i18n.language)}</dd>
        </div>
        <div className="md:col-span-2">
          <dt className="text-caption text-muted-foreground">{t("dpa.summary")}</dt>
          <dd className="text-body-sm">{loc(dpa.summaryI18n, i18n.language)}</dd>
        </div>
        {dpa.documentUri ? (
          <div className="md:col-span-2">
            <dt className="text-caption text-muted-foreground">{t("dpa.documentUri")}</dt>
            <dd>
              <a className="text-primary underline" href={dpa.documentUri}>
                {dpa.documentUri}
              </a>
            </dd>
          </div>
        ) : null}
      </dl>
      {canAccept ? (
        <form onSubmit={onAccept} className="space-y-3 rounded-lg border bg-card p-4">
          <label className="block text-sm">
            {t("dpa.controllerFr")}
            <input
              className="mt-1 w-full rounded-md border border-input bg-background px-3 py-2"
              value={controllerFr}
              onChange={(event) => setControllerFr(event.target.value)}
              placeholder={dpa.controllerNameI18n?.fr ?? ""}
            />
          </label>
          {formError ? (
            <p className="text-body-sm text-destructive" role="alert">
              {formError}
            </p>
          ) : null}
          {accepted ? <p className="text-body-sm text-muted-foreground">{t("dpa.accepted")}</p> : null}
          <Button type="submit" disabled={accept.isPending}>
            {accept.isPending ? t("common.loading") : t("dpa.accept")}
          </Button>
        </form>
      ) : (
        <p className="text-body-sm text-muted-foreground">{t("dpa.readOnly")}</p>
      )}
    </section>
  );
}
