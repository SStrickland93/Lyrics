// Runs the simulation: RUNS random sessions of the app, split across WORKERS browsers, then writes
// out/report.md (the issue list) and out/issues.json. Exits with 1 if any issue was found.
// Usage: node run.js [runs=50] [workers=4] [firstSeed=1]      Env: STEPS=actions per run (default 40)
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const RUNS = +process.argv[2] || 50, WORKERS = Math.min(+process.argv[3] || 4, RUNS), FIRST = +process.argv[4] || 1;
const OUT = process.env.SIM_OUT || path.join(__dirname, 'out');
fs.mkdirSync(OUT, { recursive: true });

const per = Math.ceil(RUNS / WORKERS), jobs = [];
for (let w = 0; w < WORKERS; w++) {
  const first = FIRST + w * per, count = Math.min(per, FIRST + RUNS - first);
  if (count <= 0) break;
  const file = path.join(OUT, 'worker-' + w + '.json');
  try { fs.unlinkSync(file); } catch (e) {}
  jobs.push(new Promise(done => {
    const ch = spawn(process.execPath, [path.join(__dirname, 'sim.js'), String(first), String(count), file], { stdio: ['ignore', 'pipe', 'inherit'] });
    ch.stdout.on('data', d => process.stdout.write(String(d).replace(/^(?=.)/gm, '[w' + w + '] ')));
    ch.on('close', code => done({ file, code, w, first, count }));
  }));
}

Promise.all(jobs).then(results => {
  const all = {};
  for (const { file: f, code, w, first, count } of results) {
    if (code) all['harness :: worker ' + w] = { kind: 'harness', detail: 'worker ' + w + ' (seeds ' + first + '–' + (first + count - 1) + ') stopped with exit code ' + code + '; see its output above', count: 1, seeds: [first], first: null };
    let j = {}; try { j = JSON.parse(fs.readFileSync(f, 'utf8')); } catch (e) { continue; }
    for (const k in j) {
      const a = all[k] || (all[k] = { kind: j[k].kind, detail: j[k].detail, count: 0, seeds: [], first: null });
      a.count += j[k].count; a.seeds.push(...j[k].seeds); if (!a.first) a.first = j[k].first;
    }
  }
  const list = Object.values(all).sort((a, b) => b.seeds.length - a.seeds.length);
  fs.writeFileSync(path.join(OUT, 'issues.json'), JSON.stringify(list, null, 1));
  const md = ['# Simulation report', '', RUNS + ' runs (seeds ' + FIRST + '–' + (FIRST + RUNS - 1) + '), ' + (+process.env.STEPS || 40) + ' actions each. ' +
    (list.length ? list.length + ' kinds of issue found.' : 'No issues found.'), ''];
  list.forEach((a, i) => {
    md.push('## ' + (i + 1) + '. ' + a.kind + ': ' + a.detail.replace(/\n/g, ' ').slice(0, 300), '',
      '- Hit in ' + a.seeds.length + ' of ' + RUNS + ' runs (' + a.count + ' times). Seeds: ' + a.seeds.slice(0, 12).join(', '));
    if (a.first) md.push('- First seen: seed ' + a.first.seed + ', ' + a.first.W + '×' + a.first.H + ', ' + a.first.layout + ' layout',
      '- Last actions: ' + (a.first.trail || []).join(' → '), '- Details: `' + JSON.stringify(a.first.ctx || {}).slice(0, 400) + '`');
    md.push('');
  });
  fs.writeFileSync(path.join(OUT, 'report.md'), md.join('\n'));
  console.log('\n' + md.slice(0, 3).join('\n') + '\nReport: ' + path.join(OUT, 'report.md'));
  process.exit(list.length ? 1 : 0);
});
