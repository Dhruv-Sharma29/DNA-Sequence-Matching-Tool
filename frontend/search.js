// v3 search page: POST /api/crispr or /api/search, follow the job over SSE when the
// API answers 202, show the hits as an alignment and as a track in igv.js.
let mode = 'crispr', genomes = [], browser = null, browserGenome = null;
const $ = id => document.getElementById(id);
const esc = s => String(s).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
const getK = () => +document.querySelector('input[name=k]:checked').value;
const setK = k => { document.querySelector(`input[name=k][value="${k}"]`).checked = true; };
const getGenome = () => document.querySelector('input[name=genome]:checked')?.value ?? '';
const setGenome = name => { const el = document.querySelector(`input[name=genome][value="${CSS.escape(name)}"]`); if (el) el.checked = true; };

// What each indexed genome is; the API only knows names, lengths and index sizes.
const ABOUT = {
  chr21: ['Human chromosome 21', 'GRCh38, NC_000021.9'],
  ecoli: ['E. coli K-12', 'Strain MG1655, NC_000913.3'],
};

async function loadGenomes() {
  try {
    const r = await fetch(API + '/genomes');
    genomes = await r.json();
    if (!genomes.length) throw new Error();
    $('genomes').innerHTML = genomes.map((g, i) => {
      const [title, sub] = ABOUT[g.name] ?? [g.name, g.sequences.map(s => s.name).join(', ')];
      return `<label class="genome"><input type="radio" name="genome" value="${esc(g.name)}"${i ? '' : ' checked'} onchange="updateButton()">` +
        `<span><b>${esc(title)}</b><span class="small">${esc(sub)}</span>` +
        `<span class="gstats">${(g.length / 1e6).toFixed(1)} Mb, index ${(g.indexBytes / 1e6).toFixed(1)} MB</span></span></label>`;
    }).join('');
    const bpb = genomes.reduce((a, g) => a + g.indexBytes, 0) / genomes.reduce((a, g) => a + g.length, 0);
    $('fact-bpb').textContent = `${bpb.toFixed(2)} bytes per base`;
    updateButton();
    fromLink();
  } catch {
    $('genomes').innerHTML = '<p class="small">No genomes to show.</p>';
    setStatus('Could not load the list of genomes. Start the API with indexed genomes, then reload this page.', true);
  }
}
loadGenomes();

function updateButton() {
  $('run').textContent = getGenome() ? `Search ${getGenome()}` : 'Search';
}

function setMode(m) {
  mode = m;
  document.querySelector(`input[name=mode][value="${m}"]`).checked = true;
  document.querySelectorAll('.crispr-only').forEach(e => e.classList.toggle('hidden', m !== 'crispr'));
  document.querySelectorAll('.search-only').forEach(e => e.classList.toggle('hidden', m !== 'search'));
  $('queries-label').textContent = m === 'crispr' ? 'Guides' : 'Patterns';
  $('queries-help').textContent = m === 'crispr'
    ? 'One per line: a 15–30 base spacer, optionally after a name.'
    : 'One per line: 8–64 bases of A, C, G and T. Mismatches allowed: at most length ÷ 5.';
  $('queries').placeholder = m === 'crispr' ? 'g1 GGCCCCACAGAGCTGGGGTC' : 'GATCGATCGA';
  preview();
}

function fillExample() {
  setMode('crispr');
  setGenome('chr21');
  updateButton();
  $('pam').value = 'NGG';
  setK(4);
  $('queries').value = 'g1 GGCCCCACAGAGCTGGGGTC';
  preview();
  $('form').scrollIntoView({ behavior: reducedMotion() ? 'auto' : 'smooth', block: 'start' });
  $('run').focus({ preventScroll: true });
}
$('example').onclick = fillExample;
$('example-hero').onclick = fillExample;
const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

// Live picture of the first query: one tile per base, the seed next to the PAM marked,
// length and GC content, and any character the API would reject.
function preview() {
  const q = parseQueries()[0];
  if (!q) { $('anatomy').innerHTML = ''; return; }
  const seq = q.seq, n = seq.length;
  const pam = mode === 'crispr' ? ($('pam').value.trim().toUpperCase() || 'NGG') : '';
  const bad = [...seq].filter(c => !'ACGT'.includes(c)).length;
  const gc = n ? Math.round(100 * [...seq].filter(c => c === 'G' || c === 'C').length / n) : 0;
  const [lo, hi] = mode === 'crispr' ? [15, 30] : [8, 64];
  const seedFrom = mode === 'crispr' ? Math.max(0, n - 12) : n;
  const tiles = [...seq].map((c, i) =>
    `<span class="tile ${'ACGT'.includes(c) ? c : 'bad'}${i >= seedFrom ? ' seed' : ''}">${esc(c)}</span>`).join('') +
    (pam ? `<span class="tile-gap"></span>` + [...pam].map(c => `<span class="tile pam">${esc(c)}</span>`).join('') : '');
  const problems = [];
  if (bad) problems.push(`${bad} ${bad === 1 ? 'character is' : 'characters are'} not A, C, G or T`);
  if (n < lo || n > hi) problems.push(`${n} bases; ${mode === 'crispr' ? 'spacers' : 'patterns'} need ${lo}–${hi}`);
  const more = parseQueries().length - 1;
  $('anatomy').innerHTML =
    `<div class="tiles" aria-hidden="true">${tiles}</div>` +
    (mode === 'crispr' ? `<div class="tile-key small"><span>Spacer, ${n} bases</span><span class="key-seed">Seed: 12 bases next to the PAM</span><span>PAM ${esc(pam)}</span></div>` : '') +
    `<p class="small${problems.length ? ' warn' : ''}">${esc(q.id === seq ? '' : q.id + ': ')}${n} bases, GC ${gc}%` +
    (mode === 'search' ? `, up to ${Math.floor(n / 5)} mismatches allowed` : '') +
    (more > 0 ? `, and ${more} more ${more === 1 ? 'query' : 'queries'}` : '') +
    (problems.length ? `. ${problems.join('; ')}.` : '') + `</p>`;
}

// Shareable links: a finished search is written to the address bar, and opening such a
// link runs it, e.g. /?mode=crispr&genome=chr21&k=4&pam=NGG&q=g1+GGCCCCACAGAGCTGGGGTC
function toLink(genome, k, pam) {
  const p = new URLSearchParams({ mode, genome, k, q: $('queries').value.trim() });
  if (mode === 'crispr') p.set('pam', pam); else p.set('strands', $('strands').value);
  history.replaceState(null, '', '?' + p);
}

function fromLink() {
  const p = new URLSearchParams(location.search);
  if (!p.get('q')) return;
  setMode(p.get('mode') === 'search' ? 'search' : 'crispr');
  if (p.get('genome')) setGenome(p.get('genome'));
  if (/^[0-4]$/.test(p.get('k') ?? '')) setK(+p.get('k'));
  if (p.get('pam')) $('pam').value = p.get('pam');
  if (['both', '+', '-'].includes(p.get('strands'))) $('strands').value = p.get('strands');
  $('queries').value = p.get('q');
  updateButton();
  preview();
  run();
}

function setStatus(msg, isError = false) {
  $('status').textContent = msg;
  $('status').classList.toggle('err', isError);
}

function setProgress(done, total) {
  $('progress').classList.toggle('hidden', total == null);
  $('progress').firstElementChild.style.width = total ? `${(100 * done / total).toFixed(0)}%` : '0';
}

// Lines of "spacer" or "name spacer" (CRISPR), or one pattern per line; # starts a comment.
function parseQueries() {
  const lines = $('queries').value.split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#'));
  if (mode === 'search') return lines.flatMap(l => l.split(/\s+/)).map(p => ({ id: p.toUpperCase(), seq: p.toUpperCase() }));
  return lines.map(l => {
    const parts = l.split(/\s+/);
    const seq = (parts.length > 1 ? parts[1] : parts[0]).toUpperCase();
    return { id: parts.length > 1 ? parts[0] : seq, seq };
  });
}

async function run() {
  const queries = parseQueries();
  if (!queries.length) { setStatus(`Enter at least one ${mode === 'crispr' ? 'guide' : 'pattern'}.`, true); return; }
  const genome = getGenome(), k = getK(), pam = $('pam').value.trim().toUpperCase() || 'NGG';
  const body = mode === 'crispr'
    ? { genome, guides: queries.map(q => ({ id: q.id, spacer: q.seq })), pam, maxMismatches: k }
    : { genome, patterns: queries.map(q => q.seq), maxMismatches: k, strands: $('strands').value };

  $('run').disabled = true;
  setStatus(`Searching ${genome}…`);
  setProgress(0, null);
  try {
    const r = await fetch(`${API}/${mode}`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    });
    const json = await r.json().catch(() => ({}));
    if (!r.ok && r.status !== 202) throw new Error(json.error || `The API answered ${r.status}.`);
    const page = r.status === 202 ? await followJob(json) : json;
    render(page, { genome, k, pam: mode === 'crispr' ? pam : '', queries });
    toLink(genome, k, pam);
  } catch (e) {
    setStatus(e.message, true);
  } finally {
    $('run').disabled = false;
    setProgress(0, null);
  }
}

// 202: the search runs as a job. Show SSE progress, then fetch the first results page.
function followJob(job) {
  setStatus(`Running as a background job: ${job.total} ${job.total === 1 ? 'query' : 'queries'}…`);
  setProgress(0, job.total);
  return new Promise((resolve, reject) => {
    const es = new EventSource(job.links.events);
    const finish = async summary => {
      es.close();
      if (summary.status === 'FAILED') return reject(new Error('The search failed: ' + summary.error));
      try {
        const r = await fetch(job.links.results + '?size=1000');
        const page = await r.json();
        if (!r.ok) throw new Error(page.error || `The API answered ${r.status}.`);
        resolve({ ...summary, links: job.links, ...page });
      } catch (e) { reject(e); }
    };
    es.addEventListener('progress', e => { const s = JSON.parse(e.data); setProgress(s.done, s.total); });
    es.addEventListener('done', e => finish(JSON.parse(e.data)));
    es.onerror = async () => {   // stream dropped: ask once for the job's state instead
      es.close();
      const s = await fetch(job.links.status).then(r => r.json()).catch(() => null);
      if (s && (s.status === 'DONE' || s.status === 'FAILED')) finish(s);
      else reject(new Error('Lost contact with the search job. Run the search again.'));
    };
  });
}

let current = [];
function render(page, req) {
  const rows = page.results, all = rows.length === page.totalRows;
  current = rows;
  const plural = mode === 'crispr' ? 'sites' : 'matches';
  const noun = page.totalRows === 1 ? (mode === 'crispr' ? 'site' : 'match') : plural;
  const what = req.queries.length === 1 ? req.queries[0].id : `${req.queries.length} ${mode === 'crispr' ? 'guides' : 'patterns'}`;
  $('out').classList.remove('hidden');
  $('out-title').textContent = `${page.totalRows.toLocaleString()} ${noun} for ${what} in ${req.genome}`;
  $('dl-tsv').href = page.links.results + '?format=tsv';
  $('dl-bed').href = page.links.results + '?format=bed';
  hitMap(rows, req);

  // Sites by mismatch count (over the rows we have: all of them unless there are over 1,000)
  const counts = Array.from({ length: req.k + 1 }, (_, k) => rows.filter(r => r.mismatches === k).length);
  const max = Math.max(1, ...counts);
  $('hist').innerHTML = `<div class="hist-label">${all ? 'By mismatches' : 'First 1,000 by mismatches'}</div>` +
    counts.map((n, k) => `<div title="${n} with ${k} mismatches"><b>${n}</b>` +
      `<i class="k${k}${n ? '' : ' zero'}" style="height:${n ? Math.max(4, 48 * n / max) : 1}px"></i><span>${k}</span></div>`).join('');

  const notes = [];
  if (!all) notes.push(`Showing the first ${rows.length.toLocaleString()}; the downloads have every row.`);
  if (page.truncated) notes.push('The search stopped at the 100,000-row limit; allow fewer mismatches to see everything.');
  setStatus(rows.length ? notes.join(' ') : `No ${plural} found. Allow more mismatches to widen the search.`);

  // Rows come grouped by query; each group starts with a reference row holding the query.
  const seqOf = Object.fromEntries(req.queries.map(q => [q.id, q.seq]));
  let html = '', last = null;
  rows.forEach((r, i) => {
    if (r.guide !== last) {
      last = r.guide;
      html += `<tr class="ref"><td colspan="3">${esc(r.guide)}</td><td class="aln">${ref(seqOf[r.guide] ?? '', req.pam)}</td></tr>`;
    }
    html += `<tr class="hit" tabindex="0" data-i="${i}" aria-label="${esc(r.chrom)} position ${r.start + 1}, ${r.strand === '-' ? 'reverse' : 'forward'} strand, ${r.mismatches} mismatches">` +
      `<td class="pos">${esc(r.chrom)}:${(r.start + 1).toLocaleString()}</td><td>${r.strand === '-' ? '−' : '+'}</td>` +
      `<td class="num">${r.mismatches}</td><td class="aln">${aln(r)}</td></tr>`;
  });
  $('hits').innerHTML = html;
  $('hits').onclick = e => { const tr = e.target.closest('tr.hit'); if (tr) goTo(rows[tr.dataset.i]); };
  $('hits').onkeydown = e => { if ((e.key === 'Enter' || e.key === ' ') && e.target.dataset.i) { e.preventDefault(); goTo(rows[e.target.dataset.i]); } };

  showTrack(req.genome, rows);
}

const ref = (seq, pam) => `<span>${esc(seq)}</span>${pam ? `<span class="pam">${esc(pam)}</span>` : ''}`;

// The API gives the site in the query's orientation with mismatched bases in lower case,
// then the PAM. Matching bases are faded; mismatches keep their base colour.
function aln(r) {
  const pamLen = (r.pam || '').length, spacerLen = r.target.length - pamLen;
  let out = '';
  for (let i = 0; i < spacerLen; i++) {
    const c = r.target[i], up = c.toUpperCase();
    out += c === up ? `<span class="m">${c}</span>` : `<span class="x ${up}" title="mismatch">${up}</span>`;
  }
  return out + (pamLen ? `<span class="pam">${esc(r.target.slice(spacerLen))}</span>` : '');
}

const locus = r => `${r.chrom}:${Math.max(1, r.start + 1 - 20)}-${r.end + 20}`;

// The chromosome as a bar, with one mark per hit, darker for fewer mismatches.
function hitMap(rows, req) {
  const g = genomes.find(x => x.name === req.genome), len = g.sequences[0].length;
  const shown = rows.filter(r => r.chrom === g.sequences[0].name);
  $('map-caption').textContent = `Where the ${rows.length === 1 ? 'hit is' : 'hits are'} on ${g.sequences[0].name}, ${(len / 1e6).toFixed(1)} Mb`;
  $('chrom').innerHTML = shown.map(r =>
    `<button type="button" tabindex="-1" class="mark k${r.mismatches}" style="left:${(100 * r.start / len).toFixed(3)}%" ` +
    `title="${(r.start + 1).toLocaleString()}, ${r.mismatches} mismatches" data-i="${rows.indexOf(r)}"></button>`).join('');
  $('chrom').onclick = e => { const m = e.target.closest('.mark'); if (m) goTo(rows[m.dataset.i]); };
  const step = len > 2e7 ? 1e7 : len > 2e6 ? 1e6 : 1e5;
  let ticks = '';
  for (let x = 0; x <= len; x += step)
    ticks += `<span style="left:${(100 * x / len).toFixed(3)}%">${x / 1e6} Mb</span>`;
  $('axis').innerHTML = ticks;
}

function goTo(r) {
  document.querySelectorAll('tr.hit.on, .mark.on').forEach(e => e.classList.remove('on'));
  document.querySelector(`tr.hit[data-i="${current.indexOf(r)}"]`)?.classList.add('on');
  document.querySelector(`.mark[data-i="${current.indexOf(r)}"]`)?.classList.add('on');
  if (browser) browser.search(locus(r));
  $('igv-div').scrollIntoView({ behavior: reducedMotion() ? 'auto' : 'smooth', block: 'nearest' });
}

async function showTrack(genomeName, rows) {
  if (typeof igv === 'undefined') { $('igv-div').textContent = 'The genome browser (igv.js) did not load, so hits are listed above only.'; return; }
  if (!rows.length) return;
  const g = genomes.find(x => x.name === genomeName);
  // ponytail: reference is the genome's first sequence; multi-sequence genomes need one FASTA with every record.
  const seq = g.sequences[0].name;
  if (browserGenome !== genomeName) {
    if (browser) igv.removeBrowser(browser);
    browser = await igv.createBrowser($('igv-div'), {
      loadDefaultGenomes: false,   // we bring our own reference; skip igv.org's genome list
      reference: { id: genomeName, name: genomeName, fastaURL: `/genomes/${seq}.fasta`, indexURL: `/genomes/${seq}.fasta.fai` },
      locus: locus(rows[0]),
    });
    browserGenome = genomeName;
  }
  browser.removeTrackByName('Hits');
  await browser.loadTrack({
    name: 'Hits', type: 'annotation', displayMode: 'EXPANDED', color: '#1f5fd1',
    features: rows.map(r => ({ chr: r.chrom, start: r.start, end: r.end, strand: r.strand,
      name: `${r.guide}, ${r.mismatches} mismatches` })),
  });
  browser.search(locus(rows[0]));
}
