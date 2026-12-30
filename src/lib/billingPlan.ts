export type BillingCycle = 'monthly' | 'yearly'

type BillingPlan = { id: string; name: string; price_monthly: number | string; is_active?: boolean }

/** Only the two current commercial plans are selectable. Trial is a status, not a plan. */
export function findBillingPlan(plans: readonly BillingPlan[], cycle: BillingCycle) {
  return plans.find(plan => plan.is_active !== false &&
    plan.name === (cycle === 'monthly' ? 'Monthly $15' : 'Yearly') &&
    (cycle !== 'monthly' || Number(plan.price_monthly) === 15))
}

/** Changing the commercial plan must not create a payment or alter access dates/status. */
export function billingPlanPatch(plans: readonly BillingPlan[], cycle: BillingCycle) {
  const plan = findBillingPlan(plans, cycle)
  if (!plan) throw new Error('Plan-ka saxda ah lama helin. Dib u fur bogga.')
  return { billing_cycle: cycle, plan_id: plan.id, monthly_price: cycle === 'monthly' ? 15 : null }
}
