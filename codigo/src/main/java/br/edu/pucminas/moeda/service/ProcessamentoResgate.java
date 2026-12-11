package br.edu.pucminas.moeda.service;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ProcessamentoResgate {
    private record Tarefa(long id, String destinatario) {
        boolean aluno() { return "ALUNO".equals(destinatario); }
    }

    private record Mensagem(String email, String titulo, String codigo) {}

    private static final Logger LOG = LoggerFactory.getLogger(ProcessamentoResgate.class);
    private final JdbcTemplate db;
    private final TransactionTemplate transacao;
    private final NotificacaoService notificacao;
    private final CicloResgateService ciclo;

    public ProcessamentoResgate(JdbcTemplate db, TransactionTemplate transacao,
            NotificacaoService notificacao, CicloResgateService ciclo) {
        this.db = db;
        this.transacao = transacao;
        this.notificacao = notificacao;
        this.ciclo = ciclo;
    }

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void enviarCupons() {
        var tarefas = db.query("""
                SELECT t.id_resgate,t.destinatario FROM envio_resgate t JOIN resgate r ON r.id=t.id_resgate
                WHERE t.concluido=FALSE AND t.tentativas<5 AND t.proxima_tentativa<=CURRENT_TIMESTAMP(6)
                  AND ((t.destinatario='ALUNO' AND r.estado='SOLICITADO')
                       OR (t.destinatario='EMPRESA' AND r.estado IN ('AGUARDANDO_UTILIZACAO','CONFIRMADO')))
                ORDER BY t.proxima_tentativa LIMIT 30
                """, (rs, linha) -> new Tarefa(rs.getLong(1), rs.getString(2)));
        for (Tarefa tarefa : tarefas) enviar(tarefa);
    }

    private void enviar(Tarefa tarefa) {
        try {
            Boolean iniciou = transacao.execute(status -> reservarTentativa(tarefa));
            if (!Boolean.TRUE.equals(iniciou)) return;
            Mensagem mensagem = transacao.execute(status -> gerarMensagem(tarefa));
            if (mensagem == null) return;
            notificacao.enviarCupom(mensagem.email(), "Cupom de resgate",
                    "Vantagem: " + mensagem.titulo() + "\nCódigo: " + mensagem.codigo());
            transacao.executeWithoutResult(status -> {
                if (tarefa.aluno()) ciclo.registrarEnvioAluno(tarefa.id());
                db.update("UPDATE envio_resgate SET concluido=TRUE WHERE id_resgate=? AND destinatario=?",
                        tarefa.id(), tarefa.destinatario());
            });
        } catch (RuntimeException ex) {
            LOG.warn("Falha ao processar envio do resgate {}", tarefa.id(), ex);
        }
    }

    private boolean reservarTentativa(Tarefa tarefa) {
        String estado = db.queryForObject("SELECT estado FROM resgate WHERE id=? FOR UPDATE", String.class, tarefa.id());
        boolean elegivel = tarefa.aluno() ? "SOLICITADO".equals(estado)
                : "AGUARDANDO_UTILIZACAO".equals(estado) || "CONFIRMADO".equals(estado);
        if (!elegivel) return false;
        int tentativa = db.update("""
                UPDATE envio_resgate SET proxima_tentativa=TIMESTAMPADD(SECOND,120*(tentativas+1),CURRENT_TIMESTAMP(6)),
                    tentativas=tentativas+1
                WHERE id_resgate=? AND destinatario=? AND concluido=FALSE AND tentativas<5
                    AND proxima_tentativa<=CURRENT_TIMESTAMP(6)
                """, tarefa.id(), tarefa.destinatario());
        return tentativa == 1;
    }

    private Mensagem gerarMensagem(Tarefa tarefa) {
        String estado = db.queryForObject("SELECT estado FROM resgate WHERE id=? FOR UPDATE", String.class, tarefa.id());
        if (tarefa.aluno() && !"SOLICITADO".equals(estado)) return null;
        if (!tarefa.aluno() && !"AGUARDANDO_UTILIZACAO".equals(estado) && !"CONFIRMADO".equals(estado)) return null;
        db.update("UPDATE resgate SET codigo=? WHERE id=? AND codigo IS NULL",
                UUID.randomUUID().toString(), tarefa.id());
        return db.queryForObject("""
                SELECT r.codigo, v.titulo, a.email AS email_aluno, e.email AS email_empresa
                FROM resgate r JOIN aluno a ON a.id_usuario=r.id_aluno
                JOIN vantagem v ON v.id=r.id_vantagem JOIN empresa_parceira e ON e.id_usuario=v.id_empresa
                WHERE r.id=?
                """, (rs, n) -> {
            String codigo = rs.getString("codigo");
            return new Mensagem(rs.getString(tarefa.aluno() ? "email_aluno" : "email_empresa"),
                    rs.getString("titulo"), codigo);
        }, tarefa.id());
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 15000)
    public void expirarCupons() {
        var ids = db.queryForList("""
                SELECT id FROM resgate WHERE estado='AGUARDANDO_UTILIZACAO'
                AND vence_em<CURRENT_DATE ORDER BY vence_em LIMIT 100
                """, Long.class);
        for (long id : ids) {
            try {
                ciclo.expirar(id);
            } catch (RuntimeException ex) {
                LOG.warn("Falha ao expirar resgate {}", id, ex);
            }
        }
    }
}
