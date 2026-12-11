import { request } from '../api/http.js';
import { toast } from '../components/toast.js';
import { confirmAction } from '../components/confirm.js';

const form = document.querySelector('#configuracao-form');
const tabelaResgates = document.querySelector('#resgates-admin');
const endpoint = '/admin/configuracoes';
const estados = new Map([
    ['SOLICITADO', 'Solicitado'],
    ['AGUARDANDO_UTILIZACAO', 'Aguardando utilização'],
    ['CONFIRMADO', 'Confirmado'],
    ['CANCELADO', 'Cancelado'],
    ['EXPIRADO', 'Expirado']
]);
let versao;

function exibir(config) {
    versao = config.versao;
    form.elements.moedasSemestre.value = config.moedasSemestre;
    form.elements.validadeCupomDias.value = config.validadeCupomDias;
}

export async function carregarConfiguracoes() {
    exibir(await request(endpoint));
    const resgates = await request('/merito/resgates');
    tabelaResgates.replaceChildren();
    if (!resgates.length) {
        const celula = tabelaResgates.insertRow().insertCell();
        celula.colSpan = 5;
        celula.className = 'empty';
        celula.textContent = 'Nenhum resgate registrado.';
        return;
    }
    for (const resgate of resgates) {
        const linha = tabelaResgates.insertRow();
        for (const valor of [resgate.id, resgate.aluno, resgate.titulo]) {
            linha.insertCell().textContent = valor ?? '—';
        }
        const status = linha.insertCell();
        status.append(badgeResgate(resgate.estado));
        if (resgate.falha_envio) {
            const aviso = document.createElement('small');
            aviso.className = 'resgate-aviso';
            aviso.textContent = 'Falha no envio';
            status.append(aviso);
        }
        const acoes = linha.insertCell();
        if (podeCancelar(resgate)) {
            acoes.append(botaoCancelar(resgate, carregarConfiguracoes, 'action danger'));
        } else {
            acoes.textContent = '—';
        }
    }
}

export function badgeResgate(estado) {
    const badge = document.createElement('span');
    badge.className = 'resgate-status';
    badge.dataset.estado = estado;
    badge.textContent = estados.get(estado) ?? estado;
    return badge;
}

export function podeCancelar(resgate) {
    return resgate.estado === 'SOLICITADO' || (resgate.estado === 'AGUARDANDO_UTILIZACAO'
        && !resgate.prazo_encerrado);
}

export function botaoCancelar(resgate, atualizar, estilo) {
    const botao = document.createElement('button');
    botao.type = 'button';
    if (estilo) botao.className = estilo;
    botao.textContent = 'Cancelar resgate';
    botao.onclick = async () => {
        if (!await confirmAction('Cancelar este resgate e devolver as moedas?')) return;
        botao.disabled = true;
        try {
            await request(`/merito/resgates/${resgate.id}/cancelar`, { method: 'POST' });
            toast('Resgate cancelado.');
            await atualizar();
        } catch (e) {
            toast(e.message, 'error');
        } finally {
            botao.disabled = false;
        }
    };
    return botao;
}

form.addEventListener('submit', async event => {
    event.preventDefault();
    const botao = form.querySelector('button');
    botao.disabled = true;
    try {
        exibir(await request(endpoint, { method: 'PUT', body: JSON.stringify({
            versao, moedasSemestre: form.elements.moedasSemestre.valueAsNumber,
            validadeCupomDias: form.elements.validadeCupomDias.valueAsNumber
        }) }));
        toast('Configurações salvas.');
    } catch (e) {
        toast(e.message, 'error');
        if (e.status === 409) {
            try { exibir(await request(endpoint)); } catch (erro) { toast(erro.message, 'error'); }
        }
    } finally {
        botao.disabled = false;
    }
});
