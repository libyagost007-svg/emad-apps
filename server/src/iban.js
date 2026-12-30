// A Libyan IBAN, as the SWIFT registry writes it: LY, 2 check digits, 3 for the bank, 3 for the branch, 15 for the account. 25 characters in all.
// This checks how it is written. It cannot say that the account exists.
export const IBAN_LEN = 25;
export function ibanOf(s) {
  const n = String(s || '').normalize('NFKC').replace(/[٠-٩]/g, c => c.charCodeAt(0) - 1632).replace(/[۰-۹]/g, c => c.charCodeAt(0) - 1776).replace(/[\s\-_.\u200e\u200f\u202a-\u202e\u2066-\u2069]/g, '').toUpperCase();
  if (!n) return { err: 'empty' }; if (!n.startsWith('LY')) return { err: 'cc' }; if (/[^0-9]/.test(n.slice(2))) return { err: 'chars' };
  if (n.length !== IBAN_LEN) return { err: 'len', n: n.length }; let r = 0; for (const c of n.slice(4) + '2134' + n.slice(2, 4)) r = (r * 10 + +c) % 97;   // L = 21, Y = 34
  return r === 1 ? { ok: true, iban: n } : { err: 'check' };
}
export const ibanShow = s => s.replace(/(.{4})(?=.)/g, '$1 ');
