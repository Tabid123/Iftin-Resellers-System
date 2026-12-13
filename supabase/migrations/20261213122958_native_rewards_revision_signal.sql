create trigger native_reward_feature_revision after insert or update or delete on public.tenant_reward_features for each row execute function native_catalog_internal.bump_revision();
