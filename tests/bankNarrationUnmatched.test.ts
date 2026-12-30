import { PGlite } from '@electric-sql/pglite';
import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { bankUnmatchedReason, customerDetail } from '@/lib/bankUnmatched';

let db: PGlite;

beforeAll(async () => {
  db = new PGlite();
  const sql = readFileSync(new URL('../supabase/migrations/20261230122249_7b1ae603-a90b-4fb3-8bf6-32ae61e4b51f.sql', import.meta.url), 'utf8');
  const parser = sql.slice(0, sql.indexOf('CREATE OR REPLACE FUNCTION public.iftin_bank_ingest'));
  expect(parser).toContain('iftin_bank_parse_narration');
  await db.exec(parser);
}, 30000);
afterAll(async () => { await db.close(); });

async function parse(narration: string | null) {
  const r = await db.query<{ j: { receiver: string | null; sender: string | null; reason: string | null } }>(
    'SELECT public.iftin_bank_parse_narration($1) AS j', [narration]);
  return r.rows[0]!.j;
}

describe('bank faahfaahin: wrong or empty number is unmatched', () => {
  it('text only ("Internet iyo ku hadal") is unmatched', async () => {
    const r = await parse('#EX:1#Internet iyo ku hadal #By: 616301362 #REF:30701738045');
    expect(r.receiver).toBeNull();
    expect(r.reason).toBe('ambiguous_or_missing_receiver');
    expect(r.sender).toBe('616301362');
  });
  it('a short wrong number ("5699") is unmatched', async () => {
    const r = await parse('#EX:1#5699#By: 615559370 #REF:30701738045');
    expect(r.receiver).toBeNull();
    expect(r.reason).toBe('ambiguous_or_missing_receiver');
  });
  it('an empty faahfaahin is unmatched', async () => {
    expect((await parse('#EX:1##By: 615559370 #REF:30701738045')).reason).toBe('ambiguous_or_missing_receiver');
    expect((await parse('')).reason).toBe('invalid_narration');
    expect((await parse(null)).reason).toBe('invalid_narration');
  });
  it('two numbers, or a number inside text, is unmatched', async () => {
    expect((await parse('#EX:1#613266060#612345678#By: 615103501 #REF:1')).reason).toBe('ambiguous_or_missing_receiver');
    expect((await parse('#EX:1#ugu shub 613266060#By: 615103501 #REF:1')).reason).toBe('ambiguous_or_missing_receiver');
    expect((await parse('#EX:1#61 3266060 #By: 615103501 #REF:1')).reason).toBe('ambiguous_or_missing_receiver');
  });
  it('one complete number is accepted, with or without 0 / 252', async () => {
    for (const n of ['613266060', '0613266060', '252613266060', ' 613266060 ']) {
      const r = await parse(`#EX:1#${n}#By: 615103501 #REF:30701738045`);
      expect(r).toEqual({ receiver: '613266060', sender: '615103501', reason: null });
    }
  });
});

describe('bank unmatched display', () => {
  it('shows what the customer typed and a Somali reason', () => {
    expect(customerDetail('#EX:1#5699#By: 615559370 #REF:1')).toBe('5699');
    expect(customerDetail('#EX:1##By: 615559370 #REF:1')).toBe('');
    expect(bankUnmatchedReason('ambiguous_or_missing_receiver')).toContain('lambar');
  });
});
