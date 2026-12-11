import { carregarAlunos } from './pages/alunos.js';
import { carregarEmpresas } from './pages/empresas.js';
import { carregarProfessores } from './pages/professores.js';
import { initTheme } from './components/theme.js';
import { toast } from './components/toast.js';
import { request } from './api/http.js';
import { abrirPortal } from './pages/portal.js?v=4';
import { carregarConfiguracoes } from './pages/configuracoes.js?v=4';
initTheme();
function activate(name) {
    for (const key of ['alunos', 'empresas', 'professores', 'configuracoes']) {
        const active = key === name;
        document.querySelector(`#panel-${key}`).hidden = !active;
        document.querySelector(`#tab-${key}`).classList.toggle('active', active);
        document.querySelector(`#tab-${key}`).setAttribute('aria-selected', String(active));
    }
    document.querySelector('#active-module').textContent = name === 'alunos' ? 'Alunos' : name === 'empresas' ? 'Empresas parceiras' : name === 'professores' ? 'Professores' : 'Configurações';
}
for (const name of ['alunos', 'empresas', 'professores', 'configuracoes']) document.querySelector(`#tab-${name}`).addEventListener('click', () => {
    activate(name);
    if (name === 'configuracoes') carregarConfiguracoes().catch(e => toast(e.message, 'error'));
});
async function show(user) {
    document.querySelector('#login-view').hidden = !!user;
    document.querySelector('#admin-view').hidden = user?.role !== 'ADMIN';
    document.querySelector('#role-view').hidden = !user || user.role === 'ADMIN';
    document.querySelector('#logout').hidden = !user;
    document.querySelector('#profile-label').textContent = user ? `${user.login} · ${user.role}` : '';
    if (!user) return;
    if (user.role === 'ADMIN') {
        const results = await Promise.allSettled([carregarAlunos(), carregarEmpresas(), carregarProfessores()]);
        for (const r of results) if (r.status === 'rejected') toast(`Erro ao carregar: ${r.reason.message}`, 'error');
    } else await abrirPortal(user);
}
document.querySelector('#login-form').addEventListener('submit', async e => {
    e.preventDefault(); try {
        const user = await request('/auth/login', { method: 'POST', body: JSON.stringify({ login: document.querySelector('#auth-login').value, senha: document.querySelector('#auth-password').value }) });
        document.querySelector('#auth-password').value = ''; await show(user);
    } catch (error) { toast(error.message, 'error'); }
});
document.querySelector('#logout').addEventListener('click', async () => { try { await request('/auth/logout', { method: 'POST' }); } catch { } location.reload(); });
try { await show(await request('/auth/me')); } catch { await show(null); }
