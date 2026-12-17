// v3 search page: POST /api/crispr or /api/search, follow the job over SSE when the
// API answers 202, list the hits and show them as a track in igv.js.
let mode = 'crispr', genomes = [], browser = null, browserGenome = null;
const $ = id => document.getElementById(id);
const esc = s => String(s).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);

async function loadGenomes() {
  try {
    const r = await fetch(API + '/genomes');
    genomes = await r.json();
    $('genome').innerHTML = genomes.map(g =>
      `<option value="${esc(g.name)}">${esc(g.name)} (${(g.length / 1e6).toFixed(1)} Mb)</option>`).join('');
  } catch {
    setStatus('Could not load the genome list: is the API running?', true);
  }
}
loadGenomes();

function setMode(m) {
  mode = m;
  $('mode-crispr').classList.toggle('on', m === 'crispr');
  $('mode-search').classList.toggle('on', m === 'search');
  document.querySelectorAll('.crispr-only').forEach(e => e.classList.toggle('hidden', m !== 'crispr'));
  document.querySelectorAll('.search-only').forEach(e => e.classList.toggle('hidden', m !== 'search'));
  $('queries-label').textContent = m === 'crispr'
    ? 'Guides: one per line, spacer or "id spacer"'
    : 'Patterns: one per line, 8–64 bases of A, C, G, T';
  $('queries').placeholder = m === 'crispr' ? 'g1 GGCCCCACAGAGCTGGGGTC' : 'GATCGATCGA';
}

$('example').onclick = e => {
  e.preventDefault();
  setMode('crispr');
  if (genomes.some(g => g.name === 'chr21')) $('genome').value = 'chr21';
  $('pam').value = 'NGG';
  $('k').value = '4';
  $('queries').value = 'g1 GGCCCCACAGAGCTGGGGTC';
  $('run').focus();
};

function setStatus(msg, isError = false) {
  $('status').textContent = msg;
  $('status').classList.toggle('err', isError);
}

function setProgress(done, total) {
  $('progress').classList.toggle('hidden', total == null);
  $('progress').firstElementChild.style.width = total ? `${(100 * done / total).toFixed(0)}%` : '0';
}

// Lines of "spacer" or "id spacer" (CRISPR), or one pattern per line; # starts a comment.
function parseQueries() {
  const lines = $('queries').value.split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#'));
  if (mode === 'search') return lines.flatMap(l => l.split(/\s+/));
  return lines.map(l => {
    const parts = l.split(/\s+/);
    return parts.length > 1 ? { id: parts[0], spacer: parts[1] } : { spacer: parts[0] };
  });
}

async function run() {
  const queries = parseQueries();
  if (!queries.length) { setStatus('Enter at least one ' + (mode === 'crispr' ? 'guide.' : 'pattern.'), true); return; }
  const genome = $('genome').value, k = +$('k').value;
  const body = mode === 'crispr'
    ? { genome, guides: queries, pam: $('pam').value.trim() || 'NGG', maxMismatches: k }
    : { genome, patterns: queries, maxMismatches: k, strands: $('strands').value };

  $('run').disabled = true;
  setStatus('Searching…');
  setProgress(0, null);
  const t0 = performance.now();
  try {
    const r = await fetch(`${API}/${mode}`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    });
    const json = await r.json().catch(() => ({}));
    if (!r.ok && r.status !== 202) throw new Error(json.error || `HTTP ${r.status}`);
    const page = r.status === 202 ? await followJob(json) : json;
    render(page, genome, queries.length, performance.now() - t0);
  } catch (e) {
    setStatus(e.message, true);
  } finally {
    $('run').disabled = false;
    setProgress(0, null);
  }
}

// 202: the search runs as a job. Show SSE progress, then fetch the first results page.
function followJob(job) {
  setStatus(`Running as a background job (${job.total} queries)…`);
  setProgress(0, job.total);
  return new Promise((resolve, reject) => {
    const es = new EventSource(job.links.events);
    const finish = async summary => {
      es.close();
      if (summary.status === 'FAILED') return reject(new Error('Job failed: ' + summary.error));
      try {
        const r = await fetch(job.links.results + '?size=1000');
        const page = await r.json();
        if (!r.ok) throw new Error(page.error || `HTTP ${r.status}`);
        resolve({ ...summary, links: job.links, ...page });
      } catch (e) { reject(e); }
    };
    es.addEventListener('progress', e => { const s = JSON.parse(e.data); setProgress(s.done, s.total); });
    es.addEventListener('done', e => finish(JSON.parse(e.data)));
    es.onerror = async () => {   // stream dropped: ask once for the job's state instead
      es.close();
      const s = await fetch(job.links.status).then(r => r.json()).catch(() => null);
      if (s && (s.status === 'DONE' || s.status === 'FAILED')) finish(s);
      else reject(new Error('Lost contact with the job; try again.'));
    };
  });
}

function render(page, genomeName, nQueries, ms) {
  const rows = page.results;
  $('out').classList.remove('hidden');
  $('out-title').textContent = `${page.totalRows.toLocaleString()} ${mode === 'crispr' ? 'sites' : 'hits'} in ${genomeName}`;
  $('dl-tsv').href = page.links.results + '?format=tsv';
  $('dl-bed').href = page.links.results + '?format=bed';
  const exact = rows.filter(r => r.mismatches === 0).length;
  $('summary').innerHTML = [
    [page.totalRows.toLocaleString(), mode === 'crispr' ? 'Sites' : 'Hits'],
    [nQueries, 'Queries'],
    [rows.length === page.totalRows ? exact : '—', 'Exact matches'],
    [`${Math.round(ms)} ms`, 'Round trip'],
  ].map(([n, l]) => `<div class="sbox"><div class="snum">${n}</div><div class="slbl">${l}</div></div>`).join('');

  const shown = rows.length < page.totalRows ? `Showing the first ${rows.length.toLocaleString()}; download TSV or BED for all.` : '';
  const capped = page.truncated ? ' The job stopped at the 100,000-row limit.' : '';
  setStatus(rows.length ? (shown + capped).trim() : 'No matches.');

  $('hits').innerHTML = rows.map((r, i) =>
    `<tr tabindex="0" data-i="${i}"><td>${esc(r.guide)}</td><td>${esc(r.chrom)}:${(r.start + 1).toLocaleString()}</td>` +
    `<td>${r.strand}</td><td>${r.mismatches}</td><td>${site(r)}</td></tr>`).join('');
  $('hits').onclick = e => { const tr = e.target.closest('tr'); if (tr) goTo(rows[tr.dataset.i]); };
  $('hits').onkeydown = e => { if (e.key === 'Enter' && e.target.dataset.i) goTo(rows[e.target.dataset.i]); };

  showTrack(genomeName, rows);
}

// The API gives the site in the query's orientation with mismatched bases in lowercase,
// followed by the PAM (CRISPR mode), which is dimmed here.
function site(r) {
  const spacerLen = r.target.length - (r.pam || '').length;
  return [...r.target].map((c, i) =>
    i >= spacerLen ? `<span style="color:var(--muted)">${c}</span>`
      : c === c.toLowerCase() ? `<span class="mm">${c.toUpperCase()}</span>` : c).join('');
}

const locus = r => `${r.chrom}:${Math.max(1, r.start + 1 - 20)}-${r.end + 20}`;

function goTo(r) {
  if (browser) browser.search(locus(r));
  $('igv-div').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
}

async function showTrack(genomeName, rows) {
  if (typeof igv === 'undefined') { $('igv-div').textContent = 'Genome browser unavailable (igv.js did not load).'; return; }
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
    name: 'Hits', type: 'annotation', displayMode: 'EXPANDED', color: '#00b89c',
    features: rows.map(r => ({ chr: r.chrom, start: r.start, end: r.end, strand: r.strand,
      name: `${r.guide} · ${r.mismatches} mm` })),
  });
  browser.search(locus(rows[0]));
}
