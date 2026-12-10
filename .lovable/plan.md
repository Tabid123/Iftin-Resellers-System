# Qorshe: Joojinta Supabase timeout-ka soo noqnoqda

## Waxa la xaqiijiyay maanta
- 18:33–18:35 UTC database-ku wuu go'ay (Cloudflare 521, kadib PGRST002 "schema cache retrying"). Tani waa server dhacay/dib-u-kicid, ma aha query xayiran.
- Kadib: 3 active, 9 idle, 0 idle-in-transaction — wax xayiran ma jirin.
- Cron hadda socda: `expire-delivery-processing-90s` (10 ilbiriqsi kasta), `expire-tenant-feature-plans` (daqiiqad kasta), nightly cleanup.
- Sawirkii hore: compute NANO, RAM 80%, Disk IO budget warning.
- Inta badan codsiyada waxay ka yimaadaan APK-yada (device lookup / delivery polling).

## Sababta ugu macquulsan (in la xaqiijiyo tallaabada 1)
Server-ka NANO (0.5 GB RAM) wuu buuxsamaa marka APK polling + cron 10s + Disk IO budget dhammaado, markaas Supabase wuu dhacaa ama dib u kiciyaa.

## Tallaabooyinka (kala horeyn)
1. **Xaqiijin (read-only):** Supabase dashboard → Reports: hubi RAM, CPU, Disk IO xilligii 18:30–18:36. Haddii Disk IO budget = 0 ama RAM ~100%, sababtu waa la xaqiijiyay.
2. **Culayska cron-ka yaree:** `expire-delivery-processing-90s` 10s → 30s (dalab xayiran 90s kadib ayuu weli soo celinayaa; dib-u-dhac ugu badnaan 20s). `expire-tenant-feature-plans` daqiiqad → 5 daqiiqo.
3. **APK polling yaree:** marka dalab sugaya uusan jirin, interval-ka u kordhi si tartiib ah (2s → 10s), marka dalab yimaadana isla markiiba u soo celi degdeg. Delivery-ga live-ka ah ma gaabinayo.
4. **Device lookup cache:** Edge Function-ku device-ka hal mar ha akhriyo oo ha kaydiyo dhowr daqiiqo, halkii uu codsi kasta database-ka u wici lahaa.
5. **Logs yaree:** Edge Functions-ka ka saar console log-yada caadiga ah; ha reebo errors oo keliya (yareeya log ingestion iyo IO).
6. **Compute:** haddii tallaabada 1 muujiso RAM/IO buuxsamay, ka kordhi NANO → MICRO (~$10/bishii, Pro credit ayaa qayb ka daboola). Tani waa xalka ugu dhaqsaha badan ee dhicitaanka joojiya.

## Waxa aan la beddelayn
USSD logic, Somtel reconciliation (wuu maqnaanayaa), Realtime, qiimaha/xirmooyinka.

## Faahfaahin farsamo
- Cron: `cron.alter_job` jobid-ka `expire-delivery-processing-90s` schedule '30 seconds'; `expire-tenant-feature-plans` '*/5 * * * *'.
- APK: backoff logic-ga polling ee Android delivery service; APK cusub ayaa loo baahan yahay — APK-yada hore isbeddel ma helayaan ilaa la cusboonaysiiyo, sidaas darteed tallaabooyinka 2, 4, 5 iyo 6 ayaa hore u yimaada.
- Device cache: in-memory Map oo TTL 5 min ah gudaha `activate-package`.
