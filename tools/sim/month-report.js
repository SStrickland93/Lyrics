// Combines the month runs (out/month/w*.json) into out/month/report.md: goal success, time taken, pain points
// grouped across people, messages shown, errors, storage growth. Usage: node month-report.js
const fs = require('fs');
const path = require('path');
const DIR = path.join(__dirname, 'out', 'month');
const all = [];
for (const f of fs.readdirSync(DIR).filter(f => /^w\d+\.json$/.test(f))) all.push(...JSON.parse(fs.readFileSync(path.join(DIR, f), 'utf8')));
all.sort((a, b) => a.persona - b.persona);
const med = a => { if (!a.length) return null; const s = a.slice().sort((x, y) => x - y); return s[Math.floor(s.length / 2)]; };
const sec = ms => ms == null ? '–' : (ms / 1000).toFixed(1) + ' s';
const md = ['# A month with the app: ' + all.length + ' people', ''];
md.push('Drives: ' + all.reduce((a, r) => a + (r.drives || 0), 0) + '. Crashed runs: ' + all.filter(r => r.crashed).length + '.', '');
md.push('| # | Who | Screen | Layout | App | Drives | Pains | Errors | Storage day 1 → last (KB) |', '|---|---|---|---|---|---|---|---|---|');
all.forEach(r => { const s = r.storage || []; md.push('| ' + r.persona + ' | ' + r.kind + ' | ' + r.screen + ' | ' + r.layout + ' | ' + (r.native ? 'Android' : 'browser') + ' | ' + (r.drives || 0) + ' | ' + (r.pain || []).length + ' | ' + (r.errors || []).length + ' | ' + (s.length ? s[0][1] + ' → ' + s[s.length - 1][1] + ' (DOM ' + s[s.length - 1][2] + ')' : '–') + ' |'); });
// goals
const G = {};
all.forEach(r => Object.entries(r.goals || {}).forEach(([g, x]) => { const a = G[g] || (G[g] = { tries: 0, ok: 0, ms: [], people: new Set(), failPeople: new Set(), notes: {} }); a.tries += x.tries; a.ok += x.ok; a.ms.push(...x.ms); a.people.add(r.persona); if (x.ok < x.tries) a.failPeople.add(r.persona); x.notes.filter(Boolean).forEach(n => { a.notes[n] = (a.notes[n] || 0) + 1; }); }));
md.push('', '## Goals', '', '| Goal | Success | Median time | People who failed it at least once |', '|---|---|---|---|');
Object.entries(G).sort((a, b) => (a[1].ok / a[1].tries) - (b[1].ok / b[1].tries)).forEach(([g, a]) => md.push('| ' + g + ' | ' + a.ok + '/' + a.tries + ' (' + Math.round(100 * a.ok / a.tries) + '%) | ' + sec(med(a.ms)) + ' | ' + [...a.failPeople].join(', ') + ' |'));
// pain, grouped by a normalised detail
const P = {};
all.forEach(r => (r.pain || []).forEach(x => { const key = x.cat + ': ' + x.detail.replace(/"[^"]*"/g, '"…"').replace(/\d+(\.\d+)?/g, '#'); const a = P[key] || (P[key] = { n: 0, people: new Set(), ex: x, kinds: new Set(), minor: !!x.minor }); a.n++; a.people.add(r.persona); a.kinds.add(r.kind); }));
md.push('', '## Pain points (grouped)', '');
Object.entries(P).sort((a, b) => b[1].people.size - a[1].people.size || b[1].n - a[1].n).forEach(([k, a]) => md.push('- **' + k + '**' + (a.minor ? ' (minor)' : '') + ' — ' + a.n + '× by ' + a.people.size + ' people (' + [...a.kinds].join(', ') + '). Example (person ' + '' + ', day ' + a.ex.day + '): ' + a.ex.detail.slice(0, 200)));
// voice phrases not understood
const V = {};
all.forEach(r => (r.pain || []).filter(x => x.cat === 'voice').forEach(x => { const ph = (/^"([^"]*)"/.exec(x.detail) || [])[1]; if (ph) { const k = ph.replace(/(play|put on|hear) .*/, '$1 …'); V[x.intent + ': ' + ph] = (V[x.intent + ': ' + ph] || 0) + 1; } }));
md.push('', '## Voice phrases that failed', '');
Object.entries(V).sort((a, b) => b[1] - a[1]).forEach(([k, n]) => md.push('- ' + k + ' (' + n + '×)'));
// messages
const M = {};
all.forEach(r => Object.entries(r.messages || {}).forEach(([k, n]) => { M[k] = (M[k] || 0) + n; }));
md.push('', '## Messages shown (most frequent first)', '');
Object.entries(M).sort((a, b) => b[1] - a[1]).slice(0, 80).forEach(([k, n]) => md.push('- ' + n + '× ' + k.slice(0, 200)));
// errors
const E = {};
all.forEach(r => (r.errors || []).forEach(e => { const k = e.replace(/\d+/g, '#').slice(0, 200); E[k] = E[k] || new Set(); E[k].add(r.persona); }));
md.push('', '## Errors', '');
Object.entries(E).sort((a, b) => b[1].size - a[1].size).forEach(([k, s]) => md.push('- ' + k + ' (people ' + [...s].join(', ') + ')'));
// small tap targets
const S = {};
all.forEach(r => Object.entries(r.small || {}).forEach(([k, v]) => { S[k] = Math.min(S[k] || 999, v); }));
md.push('', '## Small tap targets (under 40 px)', '');
Object.entries(S).forEach(([k, v]) => md.push('- ' + k + ': ' + v + ' px'));
md.push('', '## Mixes made by the end of the month', '');
all.forEach(r => md.push('- ' + r.persona + ' ' + r.kind + ': ' + ((r.playlistsMade || []).join(', ') || 'none') + (r.mixSeen != null ? ' (cards seen in Home: ' + r.mixSeen + ')' : '')));
fs.writeFileSync(path.join(DIR, 'report.md'), md.join('\n'));
console.log('wrote', path.join(DIR, 'report.md'));
