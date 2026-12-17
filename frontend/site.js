// Shared by every page: API status and (Learn mode only) the light/dark theme toggle.
const API = '/api';

async function checkHealth() {
  const txt = document.getElementById('stxt');
  try {
    const r = await fetch(API + '/health', { signal: AbortSignal.timeout(2000) });
    if (!r.ok) throw new Error();
    document.getElementById('sdot')?.classList.add('up');   // Learn mode's dot
    txt.classList.add('up');                                  // v3 pages' status line
    txt.textContent = 'API connected';
  }
  catch { txt.textContent = 'API offline'; }
}
checkHealth();

function toggleTheme() {
  const body = document.body;
  body.classList.toggle('light-theme');
  const icon = document.getElementById('theme-icon');
  icon.textContent = body.classList.contains('light-theme') ? '☀️' : '🌙';
  localStorage.setItem('theme', body.classList.contains('light-theme') ? 'light' : 'dark');
}

const themeIcon = document.getElementById('theme-icon');
if (themeIcon && localStorage.getItem('theme') === 'light') {
  document.body.classList.add('light-theme');
  themeIcon.textContent = '☀️';
}
