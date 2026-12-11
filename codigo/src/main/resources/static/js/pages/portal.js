import { badgeResgate, botaoCancelar, podeCancelar } from './configuracoes.js?v=4';
import { confirmAction } from '../components/confirm.js';
import { request } from '../api/http.js';
import { toast } from '../components/toast.js';
let currentRole = '';
const $ = id => document.getElementById(id);
function cell(row, value) { const td = row.insertCell(); td.textContent = String(value ?? ''); return td; }
function empty(tbody, colspan, message) { if (tbody.rows.length) return; const tr = tbody.insertRow(); const td = tr.insertCell(); td.colSpan = colspan; td.textContent = message; }
function formatDate(date) { return date ? new Date(date).toLocaleString('pt-BR') : '—'; }
function formatarDia(date) {
    if (!date) return '—';
    return new Date(date).toLocaleDateString('pt-BR', { day: '2-digit', month: '2-digit', year: 'numeric' });
}
async function refresh() {
    const data = await request('/merito/painel');
    if (currentRole !== 'EMPRESA') $('role-saldo').textContent = `${Number(data.saldo ?? 0).toLocaleString('pt-BR')} moedas`;
    const tb = $('extrato-lista'); tb.replaceChildren();
    for (const m of data.movimentacoes) { const tr = tb.insertRow(); cell(tr, formatDate(m.criado_em)); cell(tr, m.tipo); cell(tr, (m.id_destino === window.__meritoUserId && m.tipo !== 'RESGATE' ? '+' : '−') + m.quantidade); cell(tr, m.motivo); }
    empty(tb, 4, currentRole === 'EMPRESA' ? 'Extrato de moedas não se aplica a empresas.' : 'Nenhuma movimentação registrada.');
    if (currentRole === 'ALUNO') await loadCatalogo();
    if (currentRole === 'EMPRESA') await loadMinhasVantagens();
    if (currentRole !== 'PROFESSOR') await loadResgates();
}
let catalogoItens = [];
let paginaCatalogo = 1;
const ITENS_POR_PAGINA = 8;
function imagemVantagem(v) {
    const img = document.createElement('img'); img.src = v.foto_url; img.alt = v.titulo; img.loading = 'lazy'; img.referrerPolicy = 'no-referrer';
    img.onerror = () => { img.onerror = null; img.src = 'https://placehold.co/600x400?text=Imagem+indisponivel'; }; return img;
}
function cardVantagem(v, empresa = false) {
    const card = document.createElement('article'); card.className = 'vantagem-card';
    const title = document.createElement('h3'); title.textContent = v.titulo;
    const desc = document.createElement('p'); desc.textContent = v.descricao;
    const category = document.createElement('small'); category.textContent = v.categoria || 'Sem categoria';
    const company = document.createElement('small'); company.textContent = `${empresa ? (v.ativa ? 'Ativa' : 'Inativa') : v.empresa} · ${v.custo} moedas · ${v.quantidade_disponivel == null ? 'Disponibilidade ilimitada' : v.quantidade_disponivel + ' disponível(is)'}`;
    card.append(imagemVantagem(v), title, desc, category, company);
    return card;
}
function renderCatalogo() {
    const host = $('catalogo'); host.replaceChildren();
    const termo = $('catalogo-busca').value.trim().toLocaleLowerCase('pt-BR');
    const categoria = $('catalogo-categoria').value;
    const filtradas = catalogoItens.filter(v => (!categoria || v.categoria === categoria) && (!termo || [v.titulo, v.descricao, v.empresa, v.categoria].some(x => String(x || '').toLocaleLowerCase('pt-BR').includes(termo))));
    const paginas = Math.max(1, Math.ceil(filtradas.length / ITENS_POR_PAGINA)); paginaCatalogo = Math.min(paginaCatalogo, paginas);
    for (const v of filtradas.slice((paginaCatalogo - 1) * ITENS_POR_PAGINA, paginaCatalogo * ITENS_POR_PAGINA)) {
        const card = cardVantagem(v);
        const btn = document.createElement('button'); btn.className = 'primary'; btn.textContent = 'Resgatar';
        btn.disabled = v.quantidade_disponivel === 0; if (btn.disabled) btn.textContent = 'Esgotada';
        btn.onclick = async () => { if (!await confirmAction(`Deseja resgatar ${v.titulo} por ${v.custo} moedas?`, 'Confirmar resgate', 'Resgatar')) return; btn.disabled = true; try { await request(`/merito/resgates/${v.id}`, { method: 'POST' }); toast('Resgate solicitado. O cupom será enviado por e-mail.'); await refresh(); } catch (e) { toast(e.message, 'error'); } finally { btn.disabled = false; } };
        card.append(btn); host.append(card);
    }
    if (!filtradas.length) host.textContent = catalogoItens.length ? 'Nenhuma vantagem corresponde aos filtros.' : 'Nenhuma vantagem disponível.';
    const pag = $('catalogo-paginacao'); pag.replaceChildren();
    if (paginas > 1) {
        const prev = document.createElement('button'); prev.className = 'secondary'; prev.textContent = 'Anterior'; prev.disabled = paginaCatalogo === 1; prev.onclick = () => { paginaCatalogo--; renderCatalogo(); };
        const info = document.createElement('span'); info.textContent = `Página ${paginaCatalogo} de ${paginas} · ${filtradas.length} vantagens`;
        const next = document.createElement('button'); next.className = 'secondary'; next.textContent = 'Próxima'; next.disabled = paginaCatalogo === paginas; next.onclick = () => { paginaCatalogo++; renderCatalogo(); }; pag.append(prev, info, next);
    }
}
async function loadCatalogo() {
    catalogoItens = await request('/merito/vantagens');
    const select = $('catalogo-categoria'), anterior = select.value;
    const categorias = [...new Set(catalogoItens.map(v => v.categoria).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'pt-BR'));
    select.replaceChildren(new Option('Todas as categorias', ''));
    for (const categoria of categorias) select.add(new Option(categoria, categoria));
    select.value = categorias.includes(anterior) ? anterior : '';
    renderCatalogo();
}
async function loadMinhasVantagens() {
    const list = await request('/merito/minhas-vantagens'), host = $('minhas-vantagens'); host.replaceChildren();
    for (const v of list) {
        const line = document.createElement('div'); line.className = 'partner-benefit-item';
        const info = document.createElement('span'); info.textContent = `${v.titulo} — ${v.custo} moedas — ${v.categoria || 'Sem categoria'} — ${v.quantidade_disponivel == null ? 'Ilimitada' : v.quantidade_disponivel + ' disponível(is)'} — ${v.ativa ? 'Ativa' : 'Inativa'}`;
        const actions = document.createElement('div'); actions.className = 'partner-benefit-actions';
        const preview = document.createElement('button'); preview.className = 'secondary'; preview.textContent = 'Visualizar'; preview.onclick = () => {
            const existing = line.querySelector('.partner-preview'); if (existing) { existing.remove(); return; }
            const area = document.createElement('div'); area.className = 'partner-preview'; area.append(cardVantagem(v, true)); line.append(area);
        };
        const edit = document.createElement('button'); edit.className = 'secondary'; edit.textContent = 'Editar'; edit.onclick = () => {
            $('vantagem-id').value = v.id; $('vantagem-id').dataset.ativa = String(v.ativa); $('vantagem-titulo').value = v.titulo; $('vantagem-descricao').value = v.descricao;
            $('vantagem-foto').value = v.foto_url; $('vantagem-custo').value = v.custo; $('vantagem-categoria').value = v.categoria || '';
            $('vantagem-quantidade').value = v.quantidade_disponivel ?? '';
            $('vantagem-submit').textContent = 'Salvar alterações'; $('vantagem-cancelar').hidden = false;
            $('vantagem-form').scrollIntoView({ behavior: 'smooth', block: 'center' }); $('vantagem-titulo').focus();
        };
        const btn = document.createElement('button'); btn.className = 'secondary'; btn.textContent = v.ativa ? 'Desativar' : 'Reativar';
        btn.onclick = async () => { try { await request(`/merito/vantagens/${v.id}`, { method: 'PUT', body: JSON.stringify({ titulo: v.titulo, descricao: v.descricao, fotoUrl: v.foto_url, custo: v.custo, quantidadeDisponivel: v.quantidade_disponivel, categoria: v.categoria, ativa: !v.ativa }) }); toast('Status da vantagem atualizado.'); await refresh(); } catch (e) { toast(e.message, 'error'); } };
        actions.append(preview, edit, btn); line.append(info, actions); host.append(line);
    } if (!list.length) host.textContent = 'Você ainda não cadastrou vantagens.';
}
async function loadResgates() {
    const list = await request('/merito/resgates'), tb = $('resgates-lista'); tb.replaceChildren();
    for (const r of list) {
        const tr = tb.insertRow();
        cell(tr, formatarDia(r.criado_em));
        const vantagem = cell(tr, r.titulo);
        if (r.aluno) {
            vantagem.append(document.createElement('br'), r.aluno);
        }
        cell(tr, r.estado === 'SOLICITADO' ? '—' : r.codigo ?? '—').className = 'resgate-codigo';
        cell(tr, r.custo);
        cell(tr, formatarDia(r.vence_em));
        const status = tr.insertCell();
        status.append(badgeResgate(r.estado));
        const acoes = tr.insertCell();
        if (currentRole === 'ALUNO' && podeCancelar(r)) {
            acoes.append(botaoCancelar(r, refresh, 'action danger'));
        } else {
            acoes.textContent = '—';
        }
        if (r.falha_envio && r.estado === 'SOLICITADO') {
            const aviso = document.createElement('small');
            aviso.className = 'resgate-aviso';
            aviso.textContent = 'Falha no envio';
            acoes.append(aviso);
        }
    }
    empty(tb, 7, 'Nenhum resgate registrado.');
}
export async function abrirPortal(user) {
    currentRole = user.role; window.__meritoUserId = user.id;
    const roleLabels = { PROFESSOR: 'Professor', ALUNO: 'Aluno', EMPRESA: 'Empresa parceira' };
    $('role-title').textContent = `${roleLabels[currentRole] || currentRole} / ${user.login}`;
    $('role-overview').hidden = currentRole === 'EMPRESA';
    $('role-subtitle').textContent = currentRole === 'PROFESSOR' ? 'Reconheça seus alunos e acompanhe suas transferências.' : currentRole === 'ALUNO' ? 'Acompanhe suas moedas e descubra vantagens para resgatar.' : 'Gerencie as vantagens oferecidas e confira os cupons recebidos.';
    $('prof-actions').hidden = currentRole !== 'PROFESSOR';
    $('partner-actions').hidden = currentRole !== 'EMPRESA';
    $('catalog-section').hidden = currentRole !== 'ALUNO';
    $('history-section').hidden = currentRole === 'EMPRESA';
    $('resgates-section').hidden = currentRole === 'PROFESSOR';
    $('role-view').classList.toggle('role-is-partner', currentRole === 'EMPRESA');
    if (currentRole === 'PROFESSOR') {
        const alunos = await request('/merito/alunos'), select = $('transfer-aluno'); select.replaceChildren();
        for (const a of alunos) select.add(new Option(`${a.nome} · ${a.curso}`, a.id));
    }
    await refresh();
}
window.setInterval(() => {
    if (currentRole === 'ALUNO' || currentRole === 'EMPRESA') loadResgates().catch(() => {});
}, 15000);
$('transfer-form').addEventListener('submit', async e => {
    e.preventDefault(); try {
        await request('/merito/transferencias', { method: 'POST', body: JSON.stringify({ alunoId: Number($('transfer-aluno').value), quantidade: Number($('transfer-quantidade').value), motivo: $('transfer-motivo').value }) });
        $('transfer-form').reset(); toast('Moedas enviadas!'); await refresh();
    } catch (error) { toast(error.message, 'error'); }
});
$('catalogo-busca').addEventListener('input', () => { paginaCatalogo = 1; renderCatalogo(); });
$('catalogo-categoria').addEventListener('change', () => { paginaCatalogo = 1; renderCatalogo(); });
function resetVantagemForm() { $('vantagem-form').reset(); $('vantagem-id').value = ''; delete $('vantagem-id').dataset.ativa; $('vantagem-submit').textContent = 'Cadastrar vantagem'; $('vantagem-cancelar').hidden = true; }
$('vantagem-cancelar').addEventListener('click', resetVantagemForm);
$('vantagem-form').addEventListener('submit', async e => {
    e.preventDefault(); try {
        const id = $('vantagem-id').value; const quantity = $('vantagem-quantidade').value;
        await request(id ? `/merito/vantagens/${id}` : '/merito/vantagens', { method: id ? 'PUT' : 'POST', body: JSON.stringify({ titulo: $('vantagem-titulo').value, descricao: $('vantagem-descricao').value, fotoUrl: $('vantagem-foto').value, custo: Number($('vantagem-custo').value), quantidadeDisponivel: quantity === '' ? null : Number(quantity), categoria: $('vantagem-categoria').value.trim() || null, ativa: id ? $('vantagem-id').dataset.ativa === 'true' : true }) });
        resetVantagemForm(); toast(id ? 'Vantagem atualizada com sucesso!' : 'Vantagem cadastrada!'); await refresh();
    } catch (error) { toast(error.message, 'error'); }
});
$('cupom-form').addEventListener('submit', async e => {
    e.preventDefault(); try {
        await request('/merito/cupons/utilizar', { method: 'POST', body: JSON.stringify({ codigo: $('cupom-codigo').value.trim() }) });
        $('cupom-form').reset(); toast('Cupom validado e utilizado!'); await refresh();
    } catch (error) { toast(error.message, 'error'); }
});
