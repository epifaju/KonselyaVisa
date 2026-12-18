import { useTranslation } from "react-i18next";
import { canCompleteMockPayment, type Order } from "@/api/client";
import { Button } from "@/components/ui/button";

type Props = {
  order: Order | undefined;
  checkoutPending: boolean;
  payPending: boolean;
  onCheckout: () => void;
  onMockPay: (providerReference: string) => void;
  onStripeConfirm: (paymentId: string) => void;
};

export function JourneyPayment({
  order,
  checkoutPending,
  payPending,
  onCheckout,
  onMockPay,
  onStripeConfirm,
}: Props) {
  const { t } = useTranslation();
  const amount = formatAmount(order);
  const pendingExternal =
    order?.payment?.status === "PENDING" &&
    (order.providerCode === "STRIPE" ||
      order.providerCode === "CINETPAY" ||
      order.providerCode === "PAYDUNYA");

  if (!order) {
    return (
      <div className="space-y-3">
        <p className="text-body-sm text-muted-foreground">{t("journey.paymentHint")}</p>
        <Button type="button" className="w-full" disabled={checkoutPending} onClick={onCheckout}>
          {t("journey.checkout")}
        </Button>
      </div>
    );
  }

  return (
    <div className="space-y-3">
      <p className="text-body text-foreground">
        {amount} · {t(`status.order.${order.status}`, { defaultValue: order.status })}
      </p>
      <p className="text-body-sm text-muted-foreground">{t("journey.paymentHint")}</p>
      {canCompleteMockPayment(order) ? (
        <Button
          type="button"
          className="w-full"
          disabled={payPending}
          onClick={() => onMockPay(order.payment!.providerReference!)}
        >
          {t("journey.payAndSubmit")}
        </Button>
      ) : null}
      {order.providerCode === "MOCK" &&
      order.payment?.status === "PENDING" &&
      order.mockPaymentEnabled !== true ? (
        <p className="text-body-sm text-warning">{t("journey.mockPaymentUnavailable")}</p>
      ) : null}
      {pendingExternal ? (
        <div className="flex flex-col gap-2">
          {order.payment?.checkoutUrl?.startsWith("http") ? (
            <Button type="button" className="w-full" asChild>
              <a href={order.payment.checkoutUrl}>{t("journey.payAndSubmit")}</a>
            </Button>
          ) : null}
          <Button
            type="button"
            variant="outline"
            disabled={payPending || !order.payment?.id}
            onClick={() => onStripeConfirm(order.payment!.id)}
          >
            {t("journey.confirmPayment")}
          </Button>
        </div>
      ) : null}
      {order.status === "PENDING_MANUAL" ? (
        <p className="text-body-sm text-warning">{t("journey.manualPay")}</p>
      ) : null}
    </div>
  );
}

export function formatAmount(order: Order | undefined): string | null {
  if (!order) {
    return null;
  }
  return `${(order.amountMinor / 100).toFixed(2)} ${order.currency}`;
}
