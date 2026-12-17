// Shared by every page: API status dot and the light/dark theme toggle.
const API = '/api';

async function checkHealth() {
  try {
    const r = await fetch(API + '/health', { signal: AbortSignal.timeout(2000) });
    if (r.ok) {
      document.getElementById('sdot').className = 'sdot up';
      document.getElementById('stxt').textContent = 'API Connected';
    }
  }
  catch { document.getElementById('stxt').textContent = 'API Offline'; }
}
checkHealth();

function toggleTheme() {
  const body = document.body;
  body.classList.toggle('light-theme');
  const icon = document.getElementById('theme-icon');
  icon.textContent = body.classList.contains('light-theme') ? '☀️' : '🌙';
  localStorage.setItem('theme', body.classList.contains('light-theme') ? 'light' : 'dark');
}

if (localStorage.getItem('theme') === 'light') {
  document.body.classList.add('light-theme');
  document.getElementById('theme-icon').textContent = '☀️';
}
