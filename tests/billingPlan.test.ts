import { describe, expect, it } from 'vitest'
import { billingPlanPatch, findBillingPlan } from '../src/lib/billingPlan'
const plans = [
  { id: 'legacy', name: 'Business', price_monthly: 50, is_active: false },
  { id: 'm', name: 'Monthly $15', price_monthly: 15, is_active: true },
  { id: 'y', name: 'Yearly', price_monthly: 0, is_active: true },
]
describe('commercial subscription plan', () => {
  it('sets the matching plan, cycle and price without changing dates or status', () => {
    expect(billingPlanPatch(plans, 'monthly')).toEqual({ plan_id: 'm', billing_cycle: 'monthly', monthly_price: 15 })
    expect(billingPlanPatch(plans, 'yearly')).toEqual({ plan_id: 'y', billing_cycle: 'yearly', monthly_price: null })
  })
  it('allows monthly plan independently of trial status', () => {
    expect(findBillingPlan(plans, 'monthly')?.id).toBe('m')
  })
  it('rejects archived or incorrectly priced monthly plans', () => {
    expect(() => billingPlanPatch([{ ...plans[1], is_active: false }], 'monthly')).toThrow()
    expect(() => billingPlanPatch([{ ...plans[1], price_monthly: 20 }], 'monthly')).toThrow()
  })
})
