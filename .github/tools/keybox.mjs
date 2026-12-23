// Signing-key box: keeps an Android keystore in the repo, encrypted.
// scrypt (N=2^20, r=8, p=1, 1 GB) -> AES-256-GCM, random salt and nonce per file. Node built-ins only.
// node keybox.mjs seal <app> <keystore> <box>   | open <app> <box> <out keystore> | fp <keystore> | check <app> <keystore>
// The passphrase comes only from the environment (KEYS_PASSPHRASE) and is never printed.
import { scryptSync, randomBytes, createCipheriv, createDecipheriv, createHash } from 'node:crypto';
import { readFileSync, writeFileSync, existsSync, rmSync, renameSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const LAB_APP = 'keyslab';
const KDF = { name: 'scrypt', N: 2 ** 20, r: 8, p: 1 };
const die = (m) => { console.log(`::error::${m}`); process.exit(1); };
const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');

// keys/certs.tsv: app <tab> SHA-256 of the certificate in its published APKs
function pinned(app) {
  const f = join(root, 'keys', 'certs.tsv');
  const row = readFileSync(f, 'utf8').split('\n').map((l) => l.trim().split('\t')).find((c) => c[0] === app);
  if (!row || !/^[0-9a-f]{64}$/.test(row[1] || '')) die(`no pinned certificate for ${app} in keys/certs.tsv`);
  return row[1];
}
function fp(ks) {
  try {
    const der = execFileSync('keytool', ['-exportcert', '-keystore', ks, '-storepass', 'android', '-alias', 'androiddebugkey'], { stdio: ['ignore', 'pipe', 'ignore'] });
    return createHash('sha256').update(der).digest('hex');
  } catch { die(`not a usable keystore: ${ks}`); }
}
function check(app, ks) {
  const want = pinned(app), got = fp(ks);
  if (got !== want) die(`${app}: this is not the key of the published app (found ${got}, need ${want})`);
  // proves the private key opens too, not just the certificate
  try { execFileSync('keytool', ['-certreq', '-keystore', ks, '-storepass', 'android', '-keypass', 'android', '-alias', 'androiddebugkey'], { stdio: 'ignore' }); }
  catch { die(`${app}: the private key inside the keystore does not open`); }
  return got;
}
function passphrase(app) {
  const p = (process.env.KEYS_PASSPHRASE || '').normalize('NFC').trim();
  if (!p) die('the secret APP_KEYS_PASSPHRASE is empty or missing in the repository settings; nothing was signed and no new key was made');
  if (p.length < 24 || new Set(p).size < 10) die('the passphrase is too weak: at least 24 characters, 10 of them different');
  if (app !== LAB_APP && p.startsWith('lab-only-')) die('the lab passphrase cannot protect a real key');
  return p;
}
const derive = (p, salt, k) => scryptSync(p, salt, 32, { N: k.N, r: k.r, p: k.p, maxmem: 160 * k.N * k.r });
const aad = (b) => Buffer.from(JSON.stringify([b.v, b.app, b.cert, b.kdf.name, b.kdf.N, b.kdf.r, b.kdf.p, b.kdf.salt, b.cipher]));

const [cmd, ...a] = process.argv.slice(2);
if (cmd === 'fp') console.log(fp(a[0]));
else if (cmd === 'check') console.log(`${a[0]}: key matches the published app (${check(a[0], a[1])})`);
else if (cmd === 'seal') {
  const [app, ks, out] = a;
  if (existsSync(out)) die(`${out} already exists; it is never overwritten`);
  const cert = check(app, ks), salt = randomBytes(32), iv = randomBytes(12);
  const b = { v: 1, app, cert, kdf: { ...KDF, salt: salt.toString('base64') }, cipher: 'aes-256-gcm', iv: iv.toString('base64') };
  const c = createCipheriv('aes-256-gcm', derive(passphrase(app), salt, KDF), iv, { authTagLength: 16 });
  c.setAAD(aad(b));
  const data = Buffer.concat([c.update(readFileSync(ks)), c.final()]);
  b.tag = c.getAuthTag().toString('base64'); b.data = data.toString('base64');
  writeFileSync(out, JSON.stringify(b, null, 1) + '\n', { flag: 'wx' });
  console.log(`${app}: sealed`);
} else if (cmd === 'open') {
  const [app, box, out] = a;
  if (!existsSync(box)) die(`${box} is missing; no new key is made in its place`);
  let b; try { b = JSON.parse(readFileSync(box, 'utf8')); } catch { die(`${box} is damaged`); }
  if (b.v !== 1 || b.app !== app || b.cipher !== 'aes-256-gcm' || b.kdf?.name !== 'scrypt' || b.kdf.N !== KDF.N || b.kdf.r !== 8 || b.kdf.p !== 1) die(`${box} is not the box of ${app}`);
  if (b.cert !== pinned(app)) die(`${box} holds another key than the published ${app}`);
  let plain;
  try {
    const d = createDecipheriv('aes-256-gcm', derive(passphrase(app), Buffer.from(b.kdf.salt, 'base64'), b.kdf), Buffer.from(b.iv, 'base64'), { authTagLength: 16 });
    d.setAAD(aad(b)); d.setAuthTag(Buffer.from(b.tag, 'base64'));
    plain = Buffer.concat([d.update(Buffer.from(b.data, 'base64')), d.final()]);
  } catch { die(`${box} does not open: wrong passphrase in APP_KEYS_PASSPHRASE, or the file was changed`); }
  const tmp = `${out}.part`;
  rmSync(tmp, { force: true }); writeFileSync(tmp, plain, { mode: 0o600, flag: 'wx' });
  process.on('exit', () => rmSync(tmp, { force: true }));
  check(app, tmp); renameSync(tmp, out);
  console.log(`${app}: key opened, same certificate as the published app (${b.cert})`);
} else die('usage: keybox.mjs seal|open|check|fp');
