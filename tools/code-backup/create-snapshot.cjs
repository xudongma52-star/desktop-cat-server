// Build the exact approved blobs into a separate root commit without staging the working tree.
const fs = require('node:fs'), cp = require('node:child_process'), path = require('node:path');
const out = process.argv[2];
const read = name => JSON.parse(fs.readFileSync(path.join(out,name),'utf8').replace(/^\uFEFF/,''));
const catalog = read('public-catalog.json'), modes = read('modes.json'), receipt = read('receipt.json');
const git = (args,input) => cp.execFileSync('git',args,{input,maxBuffer:100e6}).toString().trim();
const entries = [], summary = {};
let count = 0;
for (const [group,{files,unmatched,crlf}] of Object.entries(receipt)) {
  if (!/^(releases|backups)\/[a-zA-Z0-9][a-zA-Z0-9_-]*$/.test(group)) throw Error('Unexpected group');
  if (!Number.isSafeInteger(unmatched) || unmatched<0 || !Array.isArray(crlf) || crlf.some(p=>!Object.hasOwn(files,p))) throw Error('Invalid report');
  for (const [p,id] of Object.entries(files)) {
    if (!Object.hasOwn(catalog,p)||!catalog[p].includes(id)||!['100644','100755'].includes(modes[p+':'+id])||p.split('/').some(x=>!x||x==='..'||x==='.git')) throw Error('Unapproved blob');
    entries.push(modes[p+':'+id]+' '+id+'\t'+group+'/'+p+'\0');
    count++;
  }
  summary[group]={matchedPaths:Object.keys(files).length, unmatchedKnownPaths:unmatched, originalCRLF:crlf};
}
if (!count) throw Error('Empty backup');
function add(name, data) {
  entries.push('100644 '+git(['hash-object','-w','--stdin'],data)+'\t'+name+'\0');
}
add('snapshot.json',JSON.stringify(summary,null,2)+'\n');
add('README.md',fs.readFileSync('deploy/code-backup/README.md'));
for (const name of ['README.md','build-catalog.cjs','create-snapshot.cjs','public_receipt.py','desktop-cat-code-receipt.service']) {
  add('tools/code-backup/'+name,fs.readFileSync('deploy/code-backup/'+name));
}
const index=path.resolve(out,'index-'+require('node:crypto').randomUUID());
process.env.GIT_INDEX_FILE=index;
try {
  git(['read-tree','--empty']);
  git(['update-index','-z','--index-info'],entries.join(''));
  console.log(git(['commit-tree',git(['write-tree']),'-m','Back up verified Desktop Cat release source snapshots']));
} finally {fs.rmSync(index,{force:true});}
