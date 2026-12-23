import type { Money } from '../api/types';

const moneyFormat = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' });
const compactMoneyFormat = new Intl.NumberFormat('en-US', {
  style: 'currency', currency: 'USD', notation: 'compact', maximumFractionDigits: 1,
});
const dateTimeFormat = new Intl.DateTimeFormat('en-US', { dateStyle: 'medium', timeStyle: 'short' });
const dateFormat = new Intl.DateTimeFormat('en-US', { dateStyle: 'medium' });
const monthFormat = new Intl.DateTimeFormat('en-US', { month: 'short', year: '2-digit', timeZone: 'UTC' });
const dayFormat = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', timeZone: 'UTC' });

/** Intl formats decimal strings exactly; the DOM typings just do not know it for arbitrary strings. */
export const formatMoney = (amount: Money) => moneyFormat.format(amount as `${number}`);
export const formatCompactMoney = (amount: number) => compactMoneyFormat.format(amount);
export const formatDateTime = (iso: string) => dateTimeFormat.format(new Date(iso));
export const formatDate = (iso: string) => dateFormat.format(new Date(iso));
export const formatMonth = (month: string) => monthFormat.format(new Date(`${month}-01T00:00:00Z`));
export const formatDay = (date: string) => dayFormat.format(new Date(`${date}T00:00:00Z`));

/** UNDER_REVIEW becomes "Under review". */
export function humanize(code: string) {
  const text = code.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

const MONEY_PATTERN = /^\d{1,12}(\.\d{1,2})?$/;

export function validateAmount(input: string): string | null {
  const text = input.trim();
  if (!text) return 'Enter an amount';
  if (!MONEY_PATTERN.test(text)) return 'Use a positive number with at most two decimals, such as 25.50';
  if (/^[0.]+$/.test(text)) return 'The amount must be greater than zero';
  return null;
}

/** Works in cents with BigInt, so totals of money strings stay exact. */
export function sumMoney(amounts: Money[]): Money {
  const cents = amounts.reduce((total, amount) => {
    const [whole = '0', fraction = ''] = amount.replace('-', '').split('.');
    const value = BigInt(whole + fraction.padEnd(2, '0').slice(0, 2));
    return amount.startsWith('-') ? total - value : total + value;
  }, 0n);
  const digits = (cents < 0n ? -cents : cents).toString().padStart(3, '0');
  return `${cents < 0n ? '-' : ''}${digits.slice(0, -2)}.${digits.slice(-2)}`;
}

/** Date inputs give local calendar days; the API filters on instants. */
export function startOfLocalDay(date: string, offsetDays = 0): string | undefined {
  if (!date) return undefined;
  const day = new Date(`${date}T00:00:00`);
  day.setDate(day.getDate() + offsetDays);
  return day.toISOString();
}
