set local lock_timeout = '2s';
set local statement_timeout = '10s';
create unique index if not exists payment_receipts_tenant_tx_once on public.payment_receipts(tenant_id,tx_id) where tx_id is not null and btrim(tx_id) <> '';
