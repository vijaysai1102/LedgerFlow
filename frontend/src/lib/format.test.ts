import { formatMoney, humanize, startOfLocalDay, sumMoney, validateAmount } from './format';

describe('formatMoney', () => {
  it('keeps every cent of amounts that a JavaScript number cannot represent', () => {
    expect(formatMoney('90071992547409.93')).toBe('$90,071,992,547,409.93');
  });
});

describe('sumMoney', () => {
  it('adds decimal strings exactly', () => {
    expect(sumMoney(['0.10', '0.20'])).toBe('0.30');
    expect(sumMoney(['90071992547409.93', '0.01'])).toBe('90071992547409.94');
    expect(sumMoney(['1.00', '-2.50'])).toBe('-1.50');
    expect(sumMoney([])).toBe('0.00');
  });
});

describe('validateAmount', () => {
  it.each(['1', '0.01', '25.5', ' 10.00 '])('accepts %s', (amount) => expect(validateAmount(amount)).toBeNull());
  it.each(['', '0', '0.00', '-5', '1.001', '1,000', '1e3', 'abc'])('refuses "%s"', (amount) => expect(validateAmount(amount)).not.toBeNull());
});

it('humanize turns codes into labels', () => expect(humanize('UNDER_REVIEW')).toBe('Under review'));

it('startOfLocalDay supports an inclusive end date', () => {
  expect(startOfLocalDay('')).toBeUndefined();
  const start = new Date(startOfLocalDay('2026-01-31') as string);
  const next = new Date(startOfLocalDay('2026-01-31', 1) as string);
  expect(start.getDate()).toBe(31);
  expect([next.getMonth(), next.getDate()]).toEqual([1, 1]);
});
