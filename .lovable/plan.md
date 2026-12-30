# Qorshe: Lacagaha bankiga ee Awdheegle iyo Najax

## Ujeeddo
Haddii macmiilku qaybta **Faahfaahin** ku qoro lambar maqan, gaabisan, qaloocan, ama kaba duwan dalabka la sugayo, lacagtu ha noqoto **unmatched**; dalabna ha la abuurin, xirmona ha la dirin. Isku xeer ayaa lagu daraa **Awdheegle iyo Najax**.

## Waxa la xaqiijiyay
- Labada app waxay lacagaha bankiga ku kaydsadaan `bank_transactions`, waxayna hayaan `match_status`, `match_notes`, `matched_payment_id` iyo `matched_order_id`.
- Bogga **Lacago La Heli Waayay** wuxuu hadda akhrisaa `payment_receipts` oo keliya, taasoo keenta in lacagaha bankiga ee unmatched ah ay kaga muuqdaan **Lacagaha Bank-ka**, balse aysan ku biirin liiska iyo tirada Unmatched.
- Waddada auto-match ee `bank-push-transaction` waxay hadda isku laabisaa lambarka diraha iyo lacagta; waa in lagu daraa xaqiijin ku saabsan lambarka qaataha ee Faahfaahinta.
- Awdheegle wuxuu leeyahay **Dib u dir** oo lacagaha SMS-ka loo isticmaalo; Najax bogga Unmatched wuxuu hadda muujiyaa xogta, laakiin ma laha fal dib-u-diristo.

## Tallaabooyinka
1. **Adkey xeerka Faahfaahinta labada app**
   - Faahfaahin madhan, qoraal kaliya sida `Internet iyo ku hadal`, ama lambar gaabisan sida `5699`: kaydso lacagta, dhig `unmatched`, qor sababta, ha abuurin dalab.
   - Haddii laba lambar ama ka badan la helo: `unmatched` sababtoo ah lambarka la rabo la cadda.
   - Marka dalab la sugayo jiro, auto-match waa inuu hubiyaa isla marka qaataha, diraha iyo lacagtu; haddii qaatahu ka duwan yahay dalabka, `unmatched`.
   - `TranNo` mar hore la aqbalay dib looma darafto; ilaalinta duplicate-ka hadda jirta waa la ilaaling.

2. **Isku darka bogga Lacago La Heli Waayay**
   - Tus labada nooc: SMS (`payment_receipts`) iyo Bank (`bank_transactions` oo `match_status = 'unmatched'`).
   - Bank-ka muuji: **Bank**, lacagta, lambarka EVC+ ee lacagta diray, Faahfaahinta asalka ah, `TranNo`, waqtiga iyo sababta.
   - Kala sooc falalka: tirtirida guud ee SMS-ka ha tirtirin diiwaanka bankiga.

3. **Dib-u-diristo gacan ah**
   - Awdheegle: isticmaal habka hadda jira ee **Dib u dir**, laakiin aqbal diiwaan bank ah.
   - Najax: ku dar isla fikradda, maadaama boggu hadda muujinayo oo keliya.
   - Admin-ku wuxuu geli ama xaqiijinayaa lambarka saxda ah, dooranayaa xirmada qiimaheeda la midka lacagta, kadibna xaqiijinayaa.
   - Guul ahaan: abuur hal dalab, xir `matched_order_id`, beddel xaaladda bankiga `manual_matched`, ka saar liiska Unmatched.
   - Haddii diiwaanku horey loo maamulay ama dalab hore u jiro, ha abuurin mid labaad.

4. **Tirada dashboard-ka**
   - Ka dhig Unmatched wadarta SMS + Bank, iyadoo la ilaalingo muddada la doortay.
   - Marka lacag bank ah la xalliyo, tirada iyo liisku ha yaraadaan.

5. **Tijaabo**
   - Faahfaahin madhan, `Internet iyo ku hadal`, iyo `5699`: mid walba `unmatched`, zero dalab.
   - Laba lambar: `unmatched`.
   - Qaate sax ah oo la mid ah dalabka la sugayo: hal match iyo hal activation.
   - Qaate ka duwan dalabka la sugayo: `unmatched`.
   - `TranNo` isku mar laba jeer yimaado: hal diiwaan, hal dalab ugu badnaan.
   - Dib-u-diristo guulaysata: lacagtu ka baxdaa Unmatched, dashboard-kuna wuu cusboonaataa.

## Xaddid muhiim ah
Lambar dhamaystiran oo qof kale leeyahay, nidaamku ma ogaan karo inuu qaldan yahay haddii aanu jirin dalab la sugayo oo laga barbar dhigo. Sidaas darteed dalabyada la sugayo waxaa lagu kala gartaa qaataha; khaadka tooska ahna wuxuu ku tiirsan yahay qaab-qaababka iyo xirmada ku habboon ee la helo.

## Faahfaahin farsamo
- **Awdheegle:** `bank-push-transaction`, `salaam_stage_direct_topup`, `UnmatchedPayments.tsx`, `ResendDialog.tsx`, iyo `SimpleAdminDashboard.tsx`.
- **Najax:** `bank-push-transaction`, `UnmatchedPayments.tsx`, `BankTransactions.tsx`, iyo `SimpleAdminDashboard.tsx`.
- Miisas cusub lama baahna; istiаmlaa diiwaannada iyo xiriirrada hadda jira. Ha fududeyn ammaanka: dib-u-dirista gacan waa admin oo keliya, mana furfurayso endpoint-ka bankiga.
- Labada app waa projects kala gooni ah: isbeddelka, tijaabada iyo daabacidda waa in lagu dhammeeyaa mid kasta.
