import { useTenant } from '@/contexts/TenantContext';

export function useSaleAmount() {
  const { tenant } = useTenant();
  const shillings = tenant?.market === 'hargeisa' || tenant?.slug === 'kaafiye-market';
  return (value: number | string, digits = 2) => shillings
    ? 'SHS ' + Number(value).toLocaleString('en-US', { maximumFractionDigits: 2 })
    : '$' + Number(value).toFixed(digits);
}
