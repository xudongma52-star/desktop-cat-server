// Run from the checkout. Store intermediate files outside the backup commit.
const fs = require('node:fs');
const path = require('node:path');
const cp = require('node:child_process');
const git = (args, input) => cp.execFileSync('git', args, { input, maxBuffer: 80e6 });
const out = process.argv[2];
if (!out) throw Error('Supply a local working directory');
const origin = 'https://github.com/xudongma52-star/desktop-cat-server.git';
if (git(['remote','get-url','origin']).toString().trim() !== origin) throw Error('Unexpected origin');
const tips = git(['ls-remote',origin,'refs/heads/main','refs/heads/dev']).toString().trim().split(/\r?\n/).map(x => x.split(/\s/)[0]);
const catalog = Object.create(null), modes = Object.create(null);
function add(p, oid, mode) {
  (catalog[p] ??= new Set()).add(oid);
  modes[p + ':' + oid] = mode;
}
for (const commit of git(['rev-list',...tips]).toString().trim().split(/\r?\n/)) {
  for (const entry of git(['ls-tree','-rz',commit]).toString().split('\0')) {
    const m = /^(100644|100755) blob ([a-f0-9]{40})\t(.+)$/s.exec(entry);
    if (m && (/^(apps|services|deploy)\//.test(m[3]) || ['package.json','pnpm-lock.yaml','pnpm-workspace.yaml','LICENSE','.editorconfig'].includes(m[3])))
      add(m[3],m[2],m[1]);
  }
}
// Newly reviewed paths are explicitly listed, never inferred from filename extensions.
const approved = process.argv[3] ? JSON.parse(fs.readFileSync(process.argv[3], 'utf8').replace(/^\uFEFF/,'')) : [];
for (const x of approved) {
  if (!/^(apps|services|source|web|server)\/[\w./-]+$/.test(x.path) || x.path.split('/').some(p=>p==='..'||p.startsWith('.'))) throw Error('Invalid approved path');
  if (!/^[a-f0-9]{64}$/.test(x.sha256)) throw Error('Invalid approved digest');
  const reviewed = path.join(out,'reviewed',x.sha256);
  const data = fs.readFileSync(fs.existsSync(reviewed) ? reviewed : x.path);
  if (require('node:crypto').createHash('sha256').update(data).digest('hex') !== x.sha256) throw Error('Approved code changed: '+x.path);
  // The receipt can restore uniform CRLF from LF. Mixed line endings need the exact approved bytes.
  const original = data.toString('utf8');
  const mixed = original.includes('\r\n') && /(?<!\r)\n/.test(original);
  const blob = mixed ? data : Buffer.from(original.replace(/\r\n/g,'\n'));
  add(x.path,git(['hash-object','-w','--stdin'],blob).toString().trim(),'100644');
}
fs.mkdirSync(out,{recursive:true});
fs.writeFileSync(path.join(out,'public-catalog.json'),JSON.stringify(Object.fromEntries(Object.entries(catalog).map(([p,s])=>[p,[...s]]))));
fs.writeFileSync(path.join(out,'modes.json'),JSON.stringify(modes));
